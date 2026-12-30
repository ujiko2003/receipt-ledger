package com.receiptledger.receipt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.receiptledger.receipt.ReceiptResponseParser.Invalid;
import com.receiptledger.receipt.ReceiptResponseParser.NotAReceipt;
import com.receiptledger.receipt.ReceiptResponseParser.ParseResult;
import com.receiptledger.receipt.ReceiptResponseParser.Valid;

/**
 * 모델 호출 → 검증 → (실패 시 한 번 재시도) 를 묶는다.
 * 응답이 JSON 이 아니거나 검증에 실패하면 재시도하고, 두 번 다 실패하면 {@link ExtractionFailedException}.
 * API 호출 자체의 실패({@link LlmCallException})는 SDK 가 이미 재시도했으므로 여기서는 다시 시도하지 않는다.
 */
@Service
public class ReceiptExtractionService {

	static final int MAX_ATTEMPTS = 2;

	private static final Logger log = LoggerFactory.getLogger(ReceiptExtractionService.class);

	private final ReceiptLlmClient llm;
	private final ReceiptResponseParser parser;

	public ReceiptExtractionService(ReceiptLlmClient llm, ReceiptResponseParser parser) {
		this.llm = llm;
		this.parser = parser;
	}

	public ExtractionOutcome extract(ImageInput image) {
		String lastReason = null;
		long inputTokens = 0;
		long outputTokens = 0;
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			long startNanos = System.nanoTime();
			LlmResult result;
			try {
				result = llm.extract(image);
			}
			catch (LlmCallException e) {
				log.warn("Claude 호출 실패 model={} attempt={} elapsedMs={} errorType={}",
						llm.model(), attempt, elapsedMs(startNanos), e.errorType());
				throw e;
			}
			long elapsedMs = elapsedMs(startNanos);
			inputTokens += result.inputTokens();
			outputTokens += result.outputTokens();

			ParseResult parsed = "end_turn".equals(result.stopReason())
					? parser.parse(result.text())
					: new Invalid("응답이 끝까지 생성되지 않음 (stop_reason=" + result.stopReason() + ")");

			log.info("Claude 호출 model={} attempt={} inputTokens={} outputTokens={} elapsedMs={} stopReason={} result={}",
					result.model(), attempt, result.inputTokens(), result.outputTokens(), elapsedMs,
					result.stopReason(), outcome(parsed));

			switch (parsed) {
				case Valid valid -> {
					return new ExtractionOutcome(valid.receipt(), result.model(), inputTokens, outputTokens);
				}
				case NotAReceipt notAReceipt -> throw new NotAReceiptException();
				case Invalid invalid -> lastReason = invalid.reason();
			}
		}
		throw new ExtractionFailedException(lastReason);
	}

	private static String outcome(ParseResult parsed) {
		return switch (parsed) {
			case Valid v -> "OK";
			case NotAReceipt n -> "NOT_A_RECEIPT";
			case Invalid i -> "INVALID(" + i.reason() + ")";
		};
	}

	private static long elapsedMs(long startNanos) {
		return (System.nanoTime() - startNanos) / 1_000_000;
	}

	public static class NotAReceiptException extends RuntimeException {

		NotAReceiptException() {
			super("영수증이 아닌 사진");
		}
	}

	public static class ExtractionFailedException extends RuntimeException {

		private final String reason;

		ExtractionFailedException(String reason) {
			super(reason);
			this.reason = reason;
		}

		public String reason() {
			return reason;
		}
	}
}
