package com.receiptledger.receipt;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import com.receiptledger.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 서블릿 컨테이너의 multipart 한도(spring.servlet.multipart.max-file-size)를 넘는 업로드.
 * MockMvc 는 이 한도를 적용하지 않아 실제 포트로 띄워 확인한다. Claude 는 호출되기 전에 막힌다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ReceiptUploadLimitTest {

	@LocalServerPort
	int port;

	@Test
	void uploadOverContainerLimitReturns413Json() throws Exception {
		byte[] image = Arrays.copyOf(TestImages.jpeg(), 9 * 1024 * 1024);
		String boundary = "test-boundary";
		byte[] head = ("--" + boundary + "\r\n"
				+ "Content-Disposition: form-data; name=\"image\"; filename=\"big.jpg\"\r\n"
				+ "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8);
		byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
		byte[] body = new byte[head.length + image.length + tail.length];
		System.arraycopy(head, 0, body, 0, head.length);
		System.arraycopy(image, 0, body, head.length, image.length);
		System.arraycopy(tail, 0, body, head.length + image.length, tail.length);

		HttpResponse<String> response = HttpClient.newHttpClient().send(
				HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/receipts/extract"))
						.header("Content-Type", "multipart/form-data; boundary=" + boundary)
						.POST(HttpRequest.BodyPublishers.ofByteArray(body))
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(413);
		assertThat(response.body()).isEqualTo("{\"error\":\"FILE_TOO_LARGE\"}");
	}
}
