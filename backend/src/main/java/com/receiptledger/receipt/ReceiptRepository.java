package com.receiptledger.receipt;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 추출 기록(receipt_extractions), 영수증(receipts), 품목(receipt_items) 테이블 접근.
 */
@Repository
public class ReceiptRepository {

	private final JdbcClient jdbc;

	public ReceiptRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	void insertExtraction(UUID id, String imagePath, ImageType imageType, ExtractionOutcome outcome,
			OffsetDateTime createdAt) {
		ExtractedReceipt ai = outcome.receipt();
		jdbc.sql("""
				insert into receipt_extractions (id, image_path, image_type, ai_merchant, ai_purchased_date,
				    ai_total_amount, ai_category, model, input_tokens, output_tokens, created_at)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				""")
				.params(id, imagePath, imageType.name(), ai.merchant(), ai.purchasedDate(), ai.totalAmount(),
						ai.category().name(), outcome.model(), outcome.inputTokens(), outcome.outputTokens(), createdAt)
				.update();
	}

	boolean extractionExists(UUID id) {
		return jdbc.sql("select count(*) from receipt_extractions where id = ?").param(id).query(Long.class).single() > 0;
	}

	/** @throws org.springframework.dao.DuplicateKeyException 이미 이 추출로 저장한 영수증이 있을 때 */
	long insertReceipt(ConfirmedReceipt receipt, OffsetDateTime createdAt) {
		long id = jdbc.sql("""
				insert into receipts (extraction_id, merchant, purchased_date, total_amount, category, created_at)
				values (?, ?, ?, ?, ?, ?)
				returning id
				""")
				.params(receipt.extractionId(), receipt.merchant(), receipt.purchasedDate(), receipt.totalAmount(),
						receipt.category().name(), createdAt)
				.query(Long.class).single();
		List<ReceiptItem> items = receipt.items();
		for (int i = 0; i < items.size(); i++) {
			jdbc.sql("insert into receipt_items (receipt_id, position, name, amount) values (?, ?, ?, ?)")
					.params(id, i, items.get(i).name(), items.get(i).amount())
					.update();
		}
		return id;
	}

	Optional<StoredReceipt> findReceipt(long id) {
		Optional<StoredReceipt> receipt = jdbc.sql("""
				select r.id, r.merchant, r.purchased_date, r.total_amount, r.category, r.created_at,
				       e.ai_merchant, e.ai_purchased_date, e.ai_total_amount, e.ai_category,
				       e.model, e.input_tokens, e.output_tokens
				from receipts r join receipt_extractions e on e.id = r.extraction_id
				where r.id = ?
				""").param(id).query((rs, n) -> mapReceipt(rs)).optional();
		return receipt.map(r -> r.withItems(findItems(id)));
	}

	Optional<StoredImage> findImage(long receiptId) {
		return jdbc.sql("""
				select e.image_path, e.image_type
				from receipts r join receipt_extractions e on e.id = r.extraction_id
				where r.id = ?
				""").param(receiptId)
				.query((rs, n) -> new StoredImage(rs.getString("image_path"), ImageType.valueOf(rs.getString("image_type"))))
				.optional();
	}

	private List<ReceiptItem> findItems(long receiptId) {
		return jdbc.sql("select name, amount from receipt_items where receipt_id = ? order by position")
				.param(receiptId)
				.query((rs, n) -> new ReceiptItem(rs.getString("name"), rs.getObject("amount", Long.class)))
				.list();
	}

	private static StoredReceipt mapReceipt(ResultSet rs) throws SQLException {
		return new StoredReceipt(
				rs.getLong("id"),
				rs.getString("merchant"),
				rs.getObject("purchased_date", LocalDate.class),
				rs.getLong("total_amount"),
				ReceiptCategory.valueOf(rs.getString("category")),
				List.of(),
				rs.getString("ai_merchant"),
				rs.getObject("ai_purchased_date", LocalDate.class),
				rs.getObject("ai_total_amount", Long.class),
				ReceiptCategory.valueOf(rs.getString("ai_category")),
				rs.getString("model"),
				rs.getLong("input_tokens"),
				rs.getLong("output_tokens"),
				rs.getObject("created_at", OffsetDateTime.class));
	}

	record StoredReceipt(long id, String merchant, LocalDate purchasedDate, long totalAmount, ReceiptCategory category,
			List<ReceiptItem> items, String aiMerchant, LocalDate aiPurchasedDate, Long aiTotalAmount,
			ReceiptCategory aiCategory, String model, long inputTokens, long outputTokens, OffsetDateTime createdAt) {

		StoredReceipt withCreatedAt(OffsetDateTime newCreatedAt) {
			return new StoredReceipt(id, merchant, purchasedDate, totalAmount, category, items, aiMerchant,
					aiPurchasedDate, aiTotalAmount, aiCategory, model, inputTokens, outputTokens, newCreatedAt);
		}

		StoredReceipt withItems(List<ReceiptItem> newItems) {
			return new StoredReceipt(id, merchant, purchasedDate, totalAmount, category, List.copyOf(newItems),
					aiMerchant, aiPurchasedDate, aiTotalAmount, aiCategory, model, inputTokens, outputTokens, createdAt);
		}
	}

	record StoredImage(String path, ImageType type) {
	}
}
