package com.receiptledger.receipt;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ReceiptExtractionController {

	private final ReceiptExtractionService service;
	private final ReceiptExtractionRecorder recorder;
	private final ReceiptExtractionProperties properties;

	public ReceiptExtractionController(ReceiptExtractionService service, ReceiptExtractionRecorder recorder,
			ReceiptExtractionProperties properties) {
		this.service = service;
		this.recorder = recorder;
		this.properties = properties;
	}

	/**
	 * 추출 결과. 저장 요청은 extractionId 로 이 추출을 가리킨다 (AI 값과 사진은 서버가 보관한다).
	 */
	public record ExtractionResponse(UUID extractionId, String merchant, LocalDate purchasedDate, Long totalAmount,
			ReceiptCategory category, List<ReceiptItem> items, List<String> warnings) {

		static ExtractionResponse of(UUID extractionId, ExtractedReceipt r) {
			return new ExtractionResponse(extractionId, r.merchant(), r.purchasedDate(), r.totalAmount(), r.category(),
					r.items(), r.warnings());
		}
	}

	@PostMapping(path = "/api/receipts/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ExtractionResponse extract(@RequestPart(name = "image", required = false) MultipartFile image)
			throws IOException {
		if (image == null || image.isEmpty()) {
			throw new ImageRejectedException(HttpStatus.BAD_REQUEST, "IMAGE_REQUIRED");
		}
		if (image.getSize() > properties.maxImageSize().toBytes()) {
			throw new ImageRejectedException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE");
		}
		byte[] data = image.getBytes();
		ImageType type = ImageType.detect(data)
				.orElseThrow(() -> new ImageRejectedException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE"));
		ImageInput input = new ImageInput(data, type);
		ExtractionOutcome outcome = service.extract(input);
		UUID extractionId = recorder.record(input, outcome);
		return ExtractionResponse.of(extractionId, outcome.receipt());
	}

	public static class ImageRejectedException extends RuntimeException {

		private final HttpStatus status;
		private final String error;

		ImageRejectedException(HttpStatus status, String error) {
			super(error);
			this.status = status;
			this.error = error;
		}

		HttpStatus status() {
			return status;
		}

		String error() {
			return error;
		}
	}
}
