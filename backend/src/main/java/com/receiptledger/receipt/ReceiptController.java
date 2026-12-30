package com.receiptledger.receipt;

import java.io.IOException;
import java.net.URI;
import java.nio.file.NoSuchFileException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.receiptledger.receipt.ReceiptRepository.StoredImage;
import com.receiptledger.receipt.ReceiptRepository.StoredReceipt;

/**
 * 영수증 저장(확정값)과 조회.
 */
@RestController
public class ReceiptController {

	private static final Logger log = LoggerFactory.getLogger(ReceiptController.class);

	private final ReceiptSaveRequestParser requestParser;
	private final ReceiptService service;
	private final ReceiptImageStore imageStore;

	public ReceiptController(ReceiptSaveRequestParser requestParser, ReceiptService service,
			ReceiptImageStore imageStore) {
		this.requestParser = requestParser;
		this.service = service;
		this.imageStore = imageStore;
	}

	public record SavedResponse(long id) {
	}

	public record ReceiptResponse(long id, Confirmed confirmed, Ai ai, OffsetDateTime createdAt) {

		static ReceiptResponse of(StoredReceipt r) {
			return new ReceiptResponse(r.id(),
					new Confirmed(r.merchant(), r.purchasedDate(), r.totalAmount(), r.category(), r.items()),
					new Ai(r.aiMerchant(), r.aiPurchasedDate(), r.aiTotalAmount(), r.aiCategory(), r.model(),
							r.inputTokens(), r.outputTokens()),
					r.createdAt());
		}
	}

	/** 사람이 확인한 값 */
	public record Confirmed(String merchant, LocalDate purchasedDate, long totalAmount, ReceiptCategory category,
			List<ReceiptItem> items) {
	}

	/** 추출할 때 서버가 보관한 AI 값과 호출 정보 */
	public record Ai(String merchant, LocalDate purchasedDate, Long totalAmount, ReceiptCategory category,
			String model, long inputTokens, long outputTokens) {
	}

	/** 본문을 직접 읽어 검증한다: 틀린 필드를 모두 모아 필드별 이유로 돌려주기 위해서다. */
	@PostMapping(path = "/api/receipts", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<SavedResponse> save(@RequestBody String body) {
		long id = service.save(requestParser.parse(body));
		return ResponseEntity.created(URI.create("/api/receipts/" + id)).body(new SavedResponse(id));
	}

	@GetMapping("/api/receipts/{id}")
	public ReceiptResponse get(@PathVariable long id) {
		return service.find(id).map(ReceiptResponse::of).orElseThrow(ReceiptNotFoundException::new);
	}

	@GetMapping("/api/receipts/{id}/image")
	public ResponseEntity<byte[]> image(@PathVariable long id) throws IOException {
		StoredImage image = service.findImage(id).orElseThrow(ReceiptNotFoundException::new);
		byte[] data;
		try {
			data = imageStore.read(image.path());
		}
		catch (NoSuchFileException e) {
			log.warn("영수증 사진 파일이 없다 receiptId={} path={}", id, image.path());
			throw new ImageNotFoundException();
		}
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.type().mediaType())).body(data);
	}

	public static class ReceiptNotFoundException extends RuntimeException {

		ReceiptNotFoundException() {
			super("영수증 없음");
		}
	}

	public static class ImageNotFoundException extends RuntimeException {

		ImageNotFoundException() {
			super("사진 파일 없음");
		}
	}
}
