package com.receiptledger.receipt;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ ReceiptExtractionProperties.class, ReceiptStorageProperties.class })
public class ReceiptExtractionConfig {

	/** "미래 날짜" 판정 기준. 개인용 가계부라 한국 시간으로 고정한다. */
	@Bean
	Clock receiptClock() {
		return Clock.system(ZoneId.of("Asia/Seoul"));
	}
}
