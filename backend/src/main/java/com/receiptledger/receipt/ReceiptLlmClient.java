package com.receiptledger.receipt;

/**
 * 영수증 이미지를 모델에 보내 원문 응답을 받는다. 응답 검증은 호출하는 쪽에서 한다.
 * 자동 테스트에서는 저장된 응답을 돌려주는 가짜 구현으로 바꿔 끼운다.
 */
public interface ReceiptLlmClient {

	/** 설정된 모델 이름 (로그용) */
	String model();

	/**
	 * @throws LlmCallException API 호출 자체가 실패한 경우
	 */
	LlmResult extract(ImageInput image);
}
