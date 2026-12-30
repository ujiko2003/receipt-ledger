package com.receiptledger.receipt;

import java.time.LocalDate;
import java.util.List;

/**
 * 검증을 통과한 추출 결과. 읽을 수 없는 필드는 null.
 */
public record ExtractedReceipt(
		String merchant,
		LocalDate purchasedDate,
		Long totalAmount,
		ReceiptCategory category,
		List<ReceiptItem> items,
		List<String> warnings) {
}
