package com.receiptledger.receipt;

/**
 * 모델 호출 한 번의 결과. text 는 모델이 낸 원문이며 검증 전이므로 믿지 않는다. 로그에 남기지 않는다.
 */
public record LlmResult(String text, String stopReason, String model, long inputTokens, long outputTokens) {
}
