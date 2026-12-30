package com.receiptledger.receipt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;
import com.receiptledger.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 추출 → 확인·수정 → 저장 → 조회. 실제 PostgreSQL(Testcontainers)과 임시 사진 폴더를 쓰고,
 * Claude 호출만 가짜 응답으로 바꾼다 (실제 API 를 호출하지 않는다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, ReceiptSaveApiTest.FakeLlmConfig.class })
class ReceiptSaveApiTest {

	@TestConfiguration(proxyBeanMethods = false)
	static class FakeLlmConfig {

		@Bean
		@Primary
		FakeReceiptLlmClient fakeReceiptLlmClient() {
			return new FakeReceiptLlmClient();
		}

		/** 2026-12-29 Asia/Seoul 고정 */
		@Bean
		@Primary
		Clock fixedClock() {
			return ReceiptResponseParserTest.CLOCK;
		}
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	FakeReceiptLlmClient llm;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReceiptStorageProperties storage;

	@BeforeEach
	void reset() throws IOException {
		llm.reset();
		jdbc.sql("delete from receipt_items").update();
		jdbc.sql("delete from receipts").update();
		jdbc.sql("delete from receipt_extractions").update();
		try (Stream<Path> files = Files.list(imageDir())) {
			for (Path file : files.toList()) {
				Files.delete(file);
			}
		}
	}

	@Test
	void savedWithEditsKeepsBothConfirmedAndAiValues() {
		String extractionId = extract("valid.json");

		MvcTestResult saved = save("""
				{
				  "extractionId": "%s",
				  "merchant": "고친 카페",
				  "purchasedDate": "2026-12-21",
				  "totalAmount": 8500,
				  "category": "FOOD",
				  "items": [{"name": "아메리카노", "amount": 4500}, {"name": "쿠키", "amount": 4000}]
				}
				""".formatted(extractionId));
		assertThat(saved).hasStatus(HttpStatus.CREATED);
		long id = idOf(saved);
		assertThat(saved.getResponse().getHeader("Location")).isEqualTo("/api/receipts/" + id);

		assertThat(mvc.get().uri("/api/receipts/{id}", id)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{
				  "id": %d,
				  "confirmed": {
				    "merchant": "고친 카페",
				    "purchasedDate": "2026-12-21",
				    "totalAmount": 8500,
				    "category": "FOOD",
				    "items": [{"name": "아메리카노", "amount": 4500}, {"name": "쿠키", "amount": 4000}]
				  },
				  "ai": {
				    "merchant": "테스트 카페",
				    "purchasedDate": "2026-12-20",
				    "totalAmount": 9000,
				    "category": "CAFE_SNACK",
				    "model": "fake-model",
				    "inputTokens": 1200,
				    "outputTokens": 150
				  },
				  "createdAt": "2026-12-29T10:00:00+09:00"
				}
				""".formatted(id));
	}

	@Test
	void savedWithoutEditsKeepsSameValues() {
		String extractionId = extract("valid.json");

		long id = idOf(save("""
				{
				  "extractionId": "%s",
				  "merchant": "테스트 카페",
				  "purchasedDate": "2026-12-20",
				  "totalAmount": 9000,
				  "category": "CAFE_SNACK",
				  "items": [{"name": "아메리카노", "amount": 4500}, {"name": "카페라테", "amount": 4500}]
				}
				""".formatted(extractionId)));

		var body = assertThat(mvc.get().uri("/api/receipts/{id}", id)).hasStatusOk().bodyJson();
		for (String field : new String[] { "merchant", "purchasedDate", "totalAmount", "category" }) {
			Object confirmed = JsonPath.read(getBody(id), "$.confirmed." + field);
			body.extractingPath("$.ai." + field).isEqualTo(confirmed);
		}
	}

	@Test
	void tokensOfAllAttemptsAreSummed() {
		llm.thenRespondWith("broken.txt");
		String extractionId = extract("valid.json");

		long id = idOf(save(minimalRequest(extractionId)));

		var body = assertThat(mvc.get().uri("/api/receipts/{id}", id)).bodyJson();
		body.extractingPath("$.ai.inputTokens").isEqualTo(2400);
		body.extractingPath("$.ai.outputTokens").isEqualTo(300);
	}

	@Test
	void clientSentAiValuesAreIgnored() {
		String extractionId = extract("valid.json");

		long id = idOf(save("""
				{
				  "extractionId": "%s",
				  "merchant": "테스트 카페",
				  "purchasedDate": "2026-12-20",
				  "totalAmount": 9000,
				  "category": "CAFE_SNACK",
				  "items": [],
				  "ai": {"merchant": "조작", "purchasedDate": "2026-01-01", "totalAmount": 1, "category": "ETC",
				         "model": "fake", "inputTokens": 0, "outputTokens": 0},
				  "aiTotalAmount": 1,
				  "model": "조작"
				}
				""".formatted(extractionId)));

		assertThat(mvc.get().uri("/api/receipts/{id}", id)).bodyJson().extractingPath("$.ai").isEqualTo(
				JsonPath.parse("""
						{"merchant": "테스트 카페", "purchasedDate": "2026-12-20", "totalAmount": 9000,
						 "category": "CAFE_SNACK", "model": "fake-model", "inputTokens": 1200, "outputTokens": 150}
						""").json());
	}

	@Test
	void merchantAndItemsMayBeEmpty() {
		String extractionId = extract("valid.json");

		long id = idOf(save("""
				{"extractionId": "%s", "merchant": null, "purchasedDate": "2026-12-20", "totalAmount": 9000,
				 "category": "ETC"}
				""".formatted(extractionId)));

		var body = assertThat(mvc.get().uri("/api/receipts/{id}", id)).bodyJson();
		body.extractingPath("$.confirmed.merchant").isNull();
		body.extractingPath("$.confirmed.items").asArray().isEmpty();
	}

	@Test
	void missingRequiredFieldsReturn400WithReasons() {
		String extractionId = extract("valid.json");

		MvcTestResult result = save("""
				{"extractionId": "%s", "merchant": "가게", "items": []}
				""".formatted(extractionId));

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().isStrictlyEqualTo("""
				{
				  "error": "VALIDATION_FAILED",
				  "fieldErrors": {
				    "purchasedDate": "필수",
				    "totalAmount": "필수",
				    "category": "필수"
				  }
				}
				""");
		assertThat(receiptCount()).isZero();
	}

	@Test
	void ruleViolationsReturn400WithReasons() {
		String extractionId = extract("valid.json");

		MvcTestResult result = save("""
				{"extractionId": "%s", "merchant": 3, "purchasedDate": "2026-12-30", "totalAmount": 0,
				 "category": "RESTAURANT", "items": [{"amount": 1000}, {"name": "콜라", "amount": 1.5}]}
				""".formatted(extractionId));

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().isStrictlyEqualTo("""
				{
				  "error": "VALIDATION_FAILED",
				  "fieldErrors": {
				    "merchant": "문자열이 아님",
				    "purchasedDate": "미래 날짜",
				    "totalAmount": "0 이하",
				    "category": "허용된 분류 8개 밖의 값",
				    "items[0].name": "필수",
				    "items[1].amount": "정수가 아님"
				  }
				}
				""");
		assertThat(receiptCount()).isZero();
	}

	@Test
	void formatViolationsReturn400() {
		MvcTestResult result = save("""
				{"extractionId": "not-a-uuid", "purchasedDate": "2026-02-30", "totalAmount": "9000",
				 "category": "FOOD", "items": {}}
				""");

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().isStrictlyEqualTo("""
				{
				  "error": "VALIDATION_FAILED",
				  "fieldErrors": {
				    "extractionId": "UUID 형식이 아님",
				    "purchasedDate": "존재하지 않는 날짜",
				    "totalAmount": "정수가 아님",
				    "items": "배열이 아님"
				  }
				}
				""");
	}

	@Test
	void bodyThatIsNotJsonObjectReturns400() {
		assertThat(save("[1, 2]")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
				.extractingPath("$.error").isEqualTo("VALIDATION_FAILED");
		assertThat(save("{broken")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
				.extractingPath("$.error").isEqualTo("VALIDATION_FAILED");
	}

	@Test
	void unknownExtractionReturns404() {
		assertThat(save(minimalRequest("00000000-0000-0000-0000-000000000000")))
				.hasStatus(HttpStatus.NOT_FOUND).bodyJson().isStrictlyEqualTo("""
						{"error": "EXTRACTION_NOT_FOUND"}
						""");
	}

	@Test
	void sameExtractionCannotBeSavedTwice() {
		String extractionId = extract("valid.json");
		assertThat(save(minimalRequest(extractionId))).hasStatus(HttpStatus.CREATED);

		assertThat(save(minimalRequest(extractionId))).hasStatus(HttpStatus.CONFLICT).bodyJson().isStrictlyEqualTo("""
				{"error": "ALREADY_SAVED"}
				""");
		assertThat(receiptCount()).isEqualTo(1);
	}

	@Test
	void imageIsStoredInFolderAndReadBackThroughDbPath() throws IOException {
		String extractionId = extract("valid.json", TestImages.png());
		long id = idOf(save(minimalRequest(extractionId)));

		String imagePath = jdbc.sql("""
				select e.image_path from receipts r join receipt_extractions e on e.id = r.extraction_id where r.id = ?
				""").param(id).query(String.class).single();
		assertThat(Path.of(imagePath).isAbsolute()).isFalse();
		assertThat(imagePath).doesNotContain("upload");
		assertThat(Files.readAllBytes(imageDir().resolve(imagePath))).isEqualTo(TestImages.png());

		MvcTestResult image = mvc.get().uri("/api/receipts/{id}/image", id).exchange();
		assertThat(image).hasStatusOk().hasContentType(MediaType.IMAGE_PNG);
		assertThat(image.getResponse().getContentAsByteArray()).isEqualTo(TestImages.png());
	}

	@Test
	void uploadFileNameIsNotUsedInPath() throws IOException {
		llm.thenRespondWith("valid.json");
		assertThat(mvc.post().uri("/api/receipts/extract").multipart()
				.file(new MockMultipartFile("image", "../../evil.jpg", "image/jpeg", TestImages.jpeg()))
				.exchange()).hasStatusOk();

		try (Stream<Path> files = Files.list(imageDir())) {
			assertThat(files.map(p -> p.getFileName().toString())).noneMatch(name -> name.contains("evil"));
		}
	}

	@Test
	void failedExtractionStoresNothing() throws IOException {
		llm.thenRespondWith("not-receipt.json");
		assertThat(upload(TestImages.jpeg())).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		assertThat(jdbc.sql("select count(*) from receipt_extractions").query(Long.class).single()).isZero();
		try (Stream<Path> files = Files.list(imageDir())) {
			assertThat(files).isEmpty();
		}
	}

	@Test
	void unknownReceiptReturns404() {
		assertThat(mvc.get().uri("/api/receipts/{id}", 999_999)).hasStatus(HttpStatus.NOT_FOUND).bodyJson()
				.isStrictlyEqualTo("""
						{"error": "RECEIPT_NOT_FOUND"}
						""");
		assertThat(mvc.get().uri("/api/receipts/{id}/image", 999_999)).hasStatus(HttpStatus.NOT_FOUND).bodyJson()
				.isStrictlyEqualTo("""
						{"error": "RECEIPT_NOT_FOUND"}
						""");
	}

	private String extract(String fakeResponse) {
		return extract(fakeResponse, TestImages.jpeg());
	}

	private String extract(String fakeResponse, byte[] image) {
		llm.thenRespondWith(fakeResponse);
		MvcTestResult result = upload(image);
		assertThat(result).hasStatusOk();
		return JsonPath.read(body(result), "$.extractionId");
	}

	private MvcTestResult upload(byte[] image) {
		return mvc.post().uri("/api/receipts/extract").multipart()
				.file(new MockMultipartFile("image", "upload.jpg", "image/jpeg", image))
				.exchange();
	}

	private MvcTestResult save(String json) {
		return mvc.post().uri("/api/receipts").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private static String minimalRequest(String extractionId) {
		return """
				{"extractionId": "%s", "purchasedDate": "2026-12-20", "totalAmount": 9000, "category": "CAFE_SNACK"}
				""".formatted(extractionId);
	}

	private long idOf(MvcTestResult saved) {
		assertThat(saved).hasStatus(HttpStatus.CREATED);
		return ((Number) JsonPath.read(body(saved), "$.id")).longValue();
	}

	private String getBody(long id) {
		return body(mvc.get().uri("/api/receipts/{id}", id).exchange());
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	private long receiptCount() {
		return jdbc.sql("select count(*) from receipts").query(Long.class).single();
	}

	private Path imageDir() {
		return Path.of(storage.imageDir());
	}
}
