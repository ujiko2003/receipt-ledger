package com.receiptledger.receipt;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param apiKey     ANTHROPIC_API_KEY 환경 변수에서만 온다. 비어 있으면 호출 시 502.
 * @param model      모델 이름 (CLAUDE_MODEL, 기본 claude-haiku-5-5)
 * @param timeout    호출 한 번의 시간 제한
 * @param maxRetries 일시적 오류에 대한 SDK 재시도 횟수
 * @param maxTokens  응답 최대 토큰 (생각 토큰 포함)
 */
@ConfigurationProperties("claude")
public record ClaudeProperties(String apiKey, String model, Duration timeout, int maxRetries, long maxTokens) {

	public ClaudeProperties {
		// .env 에 "CLAUDE_MODEL=" 처럼 빈 값을 두면 기본값 대신 빈 문자열이 들어온다. 빈 모델로 호출하지 않고 시작을 막는다.
		if (model == null || model.isBlank()) {
			throw new IllegalArgumentException("claude.model 이 비어 있다. CLAUDE_MODEL 을 지우거나 모델 이름을 넣어라.");
		}
	}

	@Override
	public String toString() {
		// 설정 덤프·로그에 키가 찍히지 않게 한다
		return "ClaudeProperties[model=" + model + ", timeout=" + timeout + ", maxRetries=" + maxRetries
				+ ", maxTokens=" + maxTokens + "]";
	}
}
