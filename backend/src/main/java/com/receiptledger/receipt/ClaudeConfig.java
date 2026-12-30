package com.receiptledger.receipt;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClaudeProperties.class)
public class ClaudeConfig {

	@Bean
	ReceiptLlmClient claudeReceiptLlmClient(ClaudeProperties properties) {
		return new ClaudeReceiptLlmClient(properties);
	}
}
