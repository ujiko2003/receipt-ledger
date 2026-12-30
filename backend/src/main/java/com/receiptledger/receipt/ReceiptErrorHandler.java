package com.receiptledger.receipt;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.receiptledger.receipt.ReceiptController.ImageNotFoundException;
import com.receiptledger.receipt.ReceiptController.ReceiptNotFoundException;
import com.receiptledger.receipt.ReceiptExtractionController.ImageRejectedException;
import com.receiptledger.receipt.ReceiptExtractionService.ExtractionFailedException;
import com.receiptledger.receipt.ReceiptExtractionService.NotAReceiptException;
import com.receiptledger.receipt.ReceiptSaveRequestParser.InvalidSaveRequestException;
import com.receiptledger.receipt.ReceiptService.AlreadySavedException;
import com.receiptledger.receipt.ReceiptService.ExtractionNotFoundException;

/**
 * 영수증 API 의 오류 응답. 본문은 {"error": 코드, "reason": 사유(있을 때만), "fieldErrors": {필드: 이유}(저장 검증 실패 때만)}.
 * API 키, 모델 원문 응답, 예외 메시지는 본문에 넣지 않는다.
 * <p>
 * 컨트롤러로 한정하지 않는다: multipart 한도 초과는 컨트롤러가 정해지기 전에 나서 한정하면 처리되지 않는다.
 * 나머지 예외는 이 패키지에서만 던진다.
 */
@RestControllerAdvice
public class ReceiptErrorHandler {

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ErrorResponse(String error, String reason, Map<String, String> fieldErrors) {

		static ErrorResponse of(String error) {
			return new ErrorResponse(error, null, null);
		}
	}

	@ExceptionHandler(ImageRejectedException.class)
	ResponseEntity<ErrorResponse> imageRejected(ImageRejectedException e) {
		return ResponseEntity.status(e.status()).body(ErrorResponse.of(e.error()));
	}

	/** 서블릿 컨테이너의 multipart 한도(spring.servlet.multipart.*)를 넘은 경우 */
	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<ErrorResponse> uploadTooLarge() {
		return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(ErrorResponse.of("FILE_TOO_LARGE"));
	}

	@ExceptionHandler(NotAReceiptException.class)
	ResponseEntity<ErrorResponse> notAReceipt() {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(ErrorResponse.of("NOT_A_RECEIPT"));
	}

	@ExceptionHandler(ExtractionFailedException.class)
	ResponseEntity<ErrorResponse> extractionFailed(ExtractionFailedException e) {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
				.body(new ErrorResponse("EXTRACTION_FAILED", e.reason(), null));
	}

	@ExceptionHandler(LlmCallException.class)
	ResponseEntity<ErrorResponse> llmCallFailed() {
		return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ErrorResponse.of("CLAUDE_API_ERROR"));
	}

	@ExceptionHandler(InvalidSaveRequestException.class)
	ResponseEntity<ErrorResponse> invalidSaveRequest(InvalidSaveRequestException e) {
		return ResponseEntity.badRequest().body(new ErrorResponse("VALIDATION_FAILED", null, e.fieldErrors()));
	}

	@ExceptionHandler(ExtractionNotFoundException.class)
	ResponseEntity<ErrorResponse> extractionNotFound() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("EXTRACTION_NOT_FOUND"));
	}

	@ExceptionHandler(AlreadySavedException.class)
	ResponseEntity<ErrorResponse> alreadySaved() {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of("ALREADY_SAVED"));
	}

	@ExceptionHandler(ReceiptNotFoundException.class)
	ResponseEntity<ErrorResponse> receiptNotFound() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("RECEIPT_NOT_FOUND"));
	}

	@ExceptionHandler(ImageNotFoundException.class)
	ResponseEntity<ErrorResponse> imageNotFound() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of("IMAGE_NOT_FOUND"));
	}
}
