package com.receiptledger.receipt;

import java.time.Clock;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * POST /api/receipts/extract. Claude 호출은 가짜 응답으로 바꿔 끼운다 (실제 API 를 호출하지 않는다).
 * 사진·추출 기록 보관(DB·폴더)은 가짜로 바꾸고, 실제 보관은 {@link ReceiptSaveApiTest} 에서 확인한다.
 */
@WebMvcTest(ReceiptExtractionController.class)
@Import({ ReceiptExtractionService.class, ReceiptResponseParser.class, ReceiptExtractionConfig.class,
		ReceiptExtractionApiTest.FakeLlmConfig.class })
@ExtendWith(OutputCaptureExtension.class)
class ReceiptExtractionApiTest {

	/** application.yml 의 receipt.extraction.max-image-size (7.5MB) */
	static final int MAX_IMAGE_BYTES = 7_680 * 1024;

	@TestConfiguration
	static class FakeLlmConfig {

		@Bean
		FakeReceiptLlmClient fakeReceiptLlmClient() {
			return new FakeReceiptLlmClient();
		}

		@Bean
		@Primary
		Clock fixedClock() {
			return ReceiptResponseParserTest.CLOCK;
		}
	}

	@Autowired
	MockMvcTester mvc;

	static final UUID EXTRACTION_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

	@Autowired
	FakeReceiptLlmClient llm;

	@MockitoBean
	ReceiptExtractionRecorder recorder;

	@BeforeEach
	void resetFake() {
		llm.reset();
		given(recorder.record(any(), any())).willReturn(EXTRACTION_ID);
	}

	@Test
	void success() {
		llm.thenRespondWith("valid.json");

		assertThat(upload(TestImages.jpeg())).hasStatusOk().bodyJson().isStrictlyEqualTo("""
				{
				  "extractionId": "11111111-2222-3333-4444-555555555555",
				  "merchant": "테스트 카페",
				  "purchasedDate": "2026-12-20",
				  "totalAmount": 9000,
				  "category": "CAFE_SNACK",
				  "items": [{"name": "아메리카노", "amount": 4500}, {"name": "카페라테", "amount": 4500}],
				  "warnings": []
				}
				""");
		assertThat(llm.calls()).isEqualTo(1);
	}

	@Test
	void pngAndWebpAreAccepted() {
		llm.thenRespondWith("valid.json").thenRespondWith("valid.json");

		assertThat(upload(TestImages.png())).hasStatusOk();
		assertThat(upload(TestImages.webp())).hasStatusOk();
	}

	@Test
	void brokenFirstResponseIsRetriedOnce() {
		llm.thenRespondWith("broken.txt").thenRespondWith("valid.json");

		assertThat(upload(TestImages.jpeg())).hasStatusOk().bodyJson().extractingPath("$.totalAmount").isEqualTo(9000);
		assertThat(llm.calls()).isEqualTo(2);
	}

	@Test
	void twoFailuresReturn422() {
		llm.thenRespondWith("broken.txt").thenRespondWith("broken.txt");

		MvcTestResult result = upload(TestImages.jpeg());
		assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(result).bodyJson().extractingPath("$.error").isEqualTo("EXTRACTION_FAILED");
		assertThat(result).bodyJson().extractingPath("$.reason").asString().contains("JSON");
		assertThat(llm.calls()).isEqualTo(2);
	}

	@Test
	void categoryOutsideAllowedValuesFailsValidation(CapturedOutput output) throws Exception {
		llm.thenRespondWith("invalid-category.json").thenRespondWith("invalid-category.json");

		MvcTestResult result = upload(TestImages.jpeg());
		assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(result).bodyJson().extractingPath("$.error").isEqualTo("EXTRACTION_FAILED");
		assertThat(result).bodyJson().extractingPath("$.reason").asString().contains("category");
		// 모델 원문 응답은 응답 본문과 로그에 남기지 않는다
		assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("테스트 식당", "RESTAURANT");
		assertThat(output).doesNotContain("테스트 식당", "RESTAURANT");
	}

	@Test
	void refusalOrTruncationCountsAsFailedAttempt() {
		llm.thenRespondWithStopReason("refusal").thenRespondWithStopReason("max_tokens");

		MvcTestResult result = upload(TestImages.jpeg());
		assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(result).bodyJson().extractingPath("$.reason").asString().contains("max_tokens");
		assertThat(llm.calls()).isEqualTo(2);
	}

	@Test
	void notAReceipt() {
		llm.thenRespondWith("not-receipt.json");

		MvcTestResult result = upload(TestImages.jpeg());
		assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT).bodyJson().isStrictlyEqualTo("""
				{"error": "NOT_A_RECEIPT"}
				""");
		assertThat(llm.calls()).isEqualTo(1);
		verify(recorder, never()).record(any(), any());
	}

	@Test
	void itemsSumMismatchIsReturnedAsWarning() {
		llm.thenRespondWith("items-mismatch.json");

		assertThat(upload(TestImages.jpeg())).hasStatusOk().bodyJson().extractingPath("$.warnings")
				.asArray().containsExactly("품목 합계가 총액과 다름");
	}

	@Test
	void unsupportedImageTypeReturns415() {
		assertThat(upload(TestImages.gif())).hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE).bodyJson()
				.isStrictlyEqualTo("""
						{"error": "UNSUPPORTED_MEDIA_TYPE"}
						""");
		assertThat(upload("not an image".getBytes())).hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
		assertThat(llm.calls()).isZero();
	}

	@Test
	void imageOverLimitReturns413() {
		assertThat(upload(TestImages.jpegOfSize(MAX_IMAGE_BYTES + 1))).hasStatus(HttpStatus.CONTENT_TOO_LARGE)
				.bodyJson().isStrictlyEqualTo("""
						{"error": "FILE_TOO_LARGE"}
						""");
		assertThat(llm.calls()).isZero();
	}

	@Test
	void imageAtLimitIsAccepted() {
		llm.thenRespondWith("valid.json");

		assertThat(upload(TestImages.jpegOfSize(MAX_IMAGE_BYTES))).hasStatusOk();
	}

	@Test
	void missingOrEmptyFileReturns400() {
		assertThat(mvc.post().uri("/api/receipts/extract").multipart()
				.file(new MockMultipartFile("other", "a.jpg", "image/jpeg", TestImages.jpeg())))
				.hasStatus(HttpStatus.BAD_REQUEST).bodyJson().isStrictlyEqualTo("""
						{"error": "IMAGE_REQUIRED"}
						""");
		assertThat(upload(new byte[0])).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
				.extractingPath("$.error").isEqualTo("IMAGE_REQUIRED");
		assertThat(llm.calls()).isZero();
	}

	@Test
	void claudeApiErrorReturns502WithoutDetails() {
		llm.thenFail("RateLimitException");

		assertThat(upload(TestImages.jpeg())).hasStatus(HttpStatus.BAD_GATEWAY).bodyJson().isStrictlyEqualTo("""
				{"error": "CLAUDE_API_ERROR"}
				""");
		// API 오류는 SDK 가 이미 재시도했으므로 검증 재시도를 하지 않는다
		assertThat(llm.calls()).isEqualTo(1);
	}

	@Test
	void eachClaudeCallIsLogged(CapturedOutput output) {
		llm.thenRespondWith("broken.txt").thenRespondWith("valid.json");

		upload(TestImages.jpeg());

		assertThat(output).contains(
				"model=fake-model attempt=1 inputTokens=1200 outputTokens=150",
				"model=fake-model attempt=2 inputTokens=1200 outputTokens=150");
		assertThat(output).containsPattern("attempt=2 inputTokens=\\d+ outputTokens=\\d+ elapsedMs=\\d+");
	}

	private MvcTestResult upload(byte[] image) {
		return mvc.post().uri("/api/receipts/extract").multipart()
				.file(new MockMultipartFile("image", "upload.jpg", "image/jpeg", image))
				.exchange();
	}
}
