package com.receiptledger.receipt;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ReceiptExtractionController {

	private final ReceiptExtractionService service;
	private final ReceiptExtractionProperties properties;

	public ReceiptExtractionController(ReceiptExtractionService service, ReceiptExtractionProperties properties) {
		this.service = service;
		this.properties = properties;
	}

	@PostMapping(path = "/api/receipts/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ExtractedReceipt extract(@RequestPart(name = "image", required = false) MultipartFile image)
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
		return service.extract(new ImageInput(data, type));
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
