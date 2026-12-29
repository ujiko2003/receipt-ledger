package com.receiptledger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 시작할 때 DB 에 한 번 연결해 본다. 연결할 수 없으면 예외가 나서 앱이 시작되지 않는다.
 * 커넥션 풀은 처음 쓸 때 연결하므로, 이 확인이 없으면 DB 없이도 앱이 떠 버린다.
 */
@Component
class DatabaseStartupCheck implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DatabaseStartupCheck.class);

	private final JdbcTemplate jdbcTemplate;

	DatabaseStartupCheck(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	public void run(ApplicationArguments args) {
		String version = jdbcTemplate.queryForObject("select version()", String.class);
		log.info("DB 연결 확인: {}", version);
	}
}
