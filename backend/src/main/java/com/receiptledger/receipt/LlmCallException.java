package com.receiptledger.receipt;

/**
 * 모델 API 호출 자체가 실패했다 (오류 응답, 연결 실패, 시간 초과). 클라이언트에는 502 로 알린다.
 * errorType 은 로그용 분류이며 API 키나 응답 원문을 담지 않는다.
 */
public class LlmCallException extends RuntimeException {

	private final String errorType;

	public LlmCallException(String errorType) {
		super(errorType);
		this.errorType = errorType;
	}

	public String errorType() {
		return errorType;
	}
}
