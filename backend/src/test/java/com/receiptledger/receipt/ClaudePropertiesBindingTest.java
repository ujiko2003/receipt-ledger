package com.receiptledger.receipt;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * application.yml 의 claude.* 가 환경 변수에서 어떻게 채워지는지 확인한다.
 */
class ClaudePropertiesBindingTest {

	final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withConfiguration(UserConfigurations.of(ClaudeConfig.class))
			.withPropertyValues("claude.api-key=${ANTHROPIC_API_KEY:}", "claude.model=${CLAUDE_MODEL:claude-haiku-5-5}",
					"claude.timeout=60s", "claude.max-retries=2", "claude.max-tokens=16000");

	@Test
	void modelDefaultsToHaikuWhenUnset() {
		runner.run(ctx -> assertThat(ctx.getBean(ClaudeProperties.class).model()).isEqualTo("claude-haiku-5-5"));
	}

	@Test
	void blankModelFailsStartupInsteadOfCallingApiWithEmptyModel() {
		// .env 에 "CLAUDE_MODEL=" 처럼 값 없이 남겨 두면 빈 문자열이 들어온다 (기본값이 적용되지 않는다)
		runner.withPropertyValues("CLAUDE_MODEL=").run(ctx -> assertThat(ctx).hasFailed()
				.getFailure().rootCause().hasMessageContaining("CLAUDE_MODEL"));
	}

	@Test
	void modelFromEnvironment() {
		runner.withPropertyValues("CLAUDE_MODEL=claude-sonnet-5-5")
				.run(ctx -> assertThat(ctx.getBean(ClaudeProperties.class).model()).isEqualTo("claude-sonnet-5-5"));
	}
}
