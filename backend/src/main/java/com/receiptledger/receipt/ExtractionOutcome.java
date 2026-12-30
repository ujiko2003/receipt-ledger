package com.receiptledger.receipt;

/**
 * 추출 성공 결과와 호출 정보. 토큰 수는 재시도를 포함한 모든 호출의 합이다.
 */
public record ExtractionOutcome(ExtractedReceipt receipt, String model, long inputTokens, long outputTokens) {
}
