package com.receiptledger;

import java.net.ConnectException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DB 에 연결할 수 없으면 앱이 시작되지 않아야 한다.
 * (커넥션 풀은 첫 사용 때 연결하므로, 시작 시점 확인이 없으면 DB 없이도 앱이 떠 버린다)
 */
class DatabaseStartupCheckTest {

	@Test
	void startupFailsWhenDatabaseIsUnreachable() {
		// 명령행 인자는 .env 나 환경 변수보다 우선한다. 포트 1 은 열려 있지 않아 즉시 연결이 거부된다.
		String[] args = {
				"--spring.datasource.url=jdbc:postgresql://localhost:1/unreachable",
				"--spring.datasource.username=test",
				"--spring.datasource.password=test",
				"--spring.datasource.hikari.connection-timeout=1000",
		};

		assertThatThrownBy(() -> new SpringApplicationBuilder(BackendApplication.class)
				.web(WebApplicationType.NONE)
				.run(args)
				.close())
				.rootCause()
				.isInstanceOf(ConnectException.class);
	}
}
