package com.receiptledger.receipt;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SDK 로 보내는 요청 모양과 응답 읽기를 확인한다. 실제 Claude API 대신 로컬 가짜 서버로 보낸다.
 */
class ClaudeReceiptLlmClientTest {

	static final String TEST_KEY = "test-key-not-real";

	HttpServer server;
	final AtomicReference<String> requestBody = new AtomicReference<>();
	final AtomicReference<String> authorizationHeader = new AtomicReference<>();
	final AtomicInteger requests = new AtomicInteger();
	volatile int status = 200;
	volatile String responseBody;
	volatile long delayMs;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/messages", this::handle);
		server.start();
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	void sendsImageWithStructuredOutputAndReadsUsage() {
		responseBody = messageResponse("{\\\"isReceipt\\\":true}", "end_turn", 1234, 56);

		LlmResult result = client(0, Duration.ofSeconds(5)).extract(new ImageInput(TestImages.png(), ImageType.PNG));

		assertThat(result).isEqualTo(new LlmResult("{\"isReceipt\":true}", "end_turn", "claude-haiku-5-5", 1234, 56));
		// SDK 는 설정한 API 키를 Authorization: Bearer 로 보낸다
		assertThat(authorizationHeader.get()).isEqualTo("Bearer " + TEST_KEY);

		JsonNode body = JsonMapper.builder().build().readTree(requestBody.get());
		assertThat(body.get("model").stringValue()).isEqualTo("claude-haiku-5-5");
		assertThat(body.get("max_tokens").longValue()).isEqualTo(16000);
		JsonNode image = body.get("messages").get(0).get("content").get(0);
		assertThat(image.get("type").stringValue()).isEqualTo("image");
		assertThat(image.get("source").get("media_type").stringValue()).isEqualTo("image/png");
		assertThat(image.get("source").get("data").stringValue())
				.isEqualTo(Base64.getEncoder().encodeToString(TestImages.png()));

		JsonNode schema = body.get("output_config").get("format").get("schema");
		assertThat(body.get("output_config").get("format").get("type").stringValue()).isEqualTo("json_schema");
		assertThat(schema.get("additionalProperties").booleanValue()).isFalse();
		assertThat(schema.get("properties").get("category").get("enum").valueStream().map(JsonNode::stringValue))
				.containsExactly("FOOD", "CAFE_SNACK", "TRANSPORT", "GROCERY_LIVING", "SHOPPING", "MEDICAL", "CULTURE",
						"ETC");
	}

	@Test
	void passesThroughStopReason() {
		responseBody = messageResponse("", "max_tokens", 1000, 16000);

		assertThat(client(0, Duration.ofSeconds(5)).extract(jpeg()).stopReason()).isEqualTo("max_tokens");
	}

	@Test
	void apiErrorBecomesLlmCallExceptionWithoutResponseText() {
		status = 500;
		responseBody = """
				{"type":"error","error":{"type":"api_error","message":"secret-ish detail"}}
				""";

		assertThatThrownBy(() -> client(0, Duration.ofSeconds(5)).extract(jpeg()))
				.isInstanceOf(LlmCallException.class)
				.hasMessageContaining("status=500")
				.hasMessageNotContaining("secret-ish detail")
				.hasMessageNotContaining(TEST_KEY);
	}

	@Test
	void sdkRetriesTransientErrors() {
		status = 529;
		responseBody = """
				{"type":"error","error":{"type":"overloaded_error","message":"overloaded"}}
				""";

		assertThatThrownBy(() -> client(2, Duration.ofSeconds(5)).extract(jpeg())).isInstanceOf(LlmCallException.class);
		assertThat(requests.get()).isEqualTo(3);
	}

	@Test
	void timeoutBecomesLlmCallException() {
		delayMs = 2000;
		responseBody = messageResponse("{}", "end_turn", 1, 1);

		assertThatThrownBy(() -> client(0, Duration.ofMillis(300)).extract(jpeg())).isInstanceOf(LlmCallException.class);
	}

	@Test
	void missingApiKeyFailsWithoutCallingApi() {
		ClaudeReceiptLlmClient noKey = new ClaudeReceiptLlmClient(
				new ClaudeProperties("", "claude-haiku-5-5", Duration.ofSeconds(5), 0, 16000), baseUrl());

		assertThatThrownBy(() -> noKey.extract(jpeg())).isInstanceOf(LlmCallException.class)
				.hasMessage("API_KEY_MISSING");
		assertThat(requests.get()).isZero();
	}

	@Test
	void propertiesToStringHidesApiKey() {
		assertThat(new ClaudeProperties(TEST_KEY, "m", Duration.ofSeconds(1), 0, 1).toString()).doesNotContain(TEST_KEY);
	}

	private ClaudeReceiptLlmClient client(int maxRetries, Duration timeout) {
		return new ClaudeReceiptLlmClient(
				new ClaudeProperties(TEST_KEY, "claude-haiku-5-5", timeout, maxRetries, 16000), baseUrl());
	}

	private String baseUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	private static ImageInput jpeg() {
		return new ImageInput(TestImages.jpeg(), ImageType.JPEG);
	}

	private void handle(HttpExchange exchange) throws IOException {
		requests.incrementAndGet();
		requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		authorizationHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
		if (delayMs > 0) {
			try {
				Thread.sleep(delayMs);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		// SDK 가 재시도 전에 기다리는 시간을 줄인다
		exchange.getResponseHeaders().add("retry-after-ms", "10");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}

	private static String messageResponse(String escapedText, String stopReason, long inputTokens, long outputTokens) {
		return """
				{"id":"msg_test","type":"message","role":"assistant","model":"claude-haiku-5-5",
				 "content":[{"type":"text","text":"%s"}],
				 "stop_reason":"%s","stop_sequence":null,
				 "usage":{"input_tokens":%d,"output_tokens":%d}}
				""".formatted(escapedText, stopReason, inputTokens, outputTokens);
	}
}
