package com.receiptledger.receipt;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ImageBlockParam;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.TextBlockParam;

/**
 * Claude API 로 영수증을 추출한다. 응답 형식은 구조화 출력(output_config.format)으로 JSON 스키마에 묶는다.
 * 스키마가 막지 못하는 값 규칙(0 이하 금액, 미래 날짜 등)은 {@link ReceiptResponseParser} 가 검증한다.
 */
class ClaudeReceiptLlmClient implements ReceiptLlmClient {

	private static final Logger log = LoggerFactory.getLogger(ClaudeReceiptLlmClient.class);

	static final String SYSTEM_PROMPT = """
			너는 한국 영수증 사진에서 정보를 뽑는 추출기다. 사진에 실제로 보이는 내용만 정해진 JSON 형식으로 답한다.

			규칙:
			- 읽을 수 없거나 사진에 없는 값은 null 로 둔다. 추측해서 채우지 않는다.
			- 금액은 원 단위 정수로 쓴다. 쉼표, '원', 통화 기호는 뺀다.
			- totalAmount 는 실제로 결제한 최종 금액이다 (할인 반영 후, 합계·결제금액·받을금액 등).
			- purchasedDate 는 거래 날짜를 YYYY-MM-DD 로 쓴다.
			- items 는 품목 줄마다 이름과 그 줄의 금액이다. 품목이 안 보이면 빈 배열로 둔다.
			- category 는 가게와 품목을 보고 다음 중 하나를 고른다:
			  FOOD(식비: 식당·배달), CAFE_SNACK(카페·간식·베이커리), TRANSPORT(교통: 택시·주유·주차·대중교통),
			  GROCERY_LIVING(생활·마트: 장보기·생필품·편의점), SHOPPING(쇼핑: 의류·전자제품·온라인),
			  MEDICAL(의료: 병원·약국), CULTURE(문화·여가: 영화·공연·도서·운동), ETC(기타: 어디에도 맞지 않을 때)
			- 사진이 영수증이 아니면 isReceipt 를 false 로 하고, 나머지는 null·빈 배열, category 는 ETC 로 둔다.
			""";

	static final String USER_PROMPT = "이 영수증의 정보를 추출해줘.";

	private final ClaudeProperties properties;
	private final AnthropicClient client;
	private final JsonOutputFormat outputFormat = JsonOutputFormat.builder().schema(schema()).build();

	ClaudeReceiptLlmClient(ClaudeProperties properties) {
		this(properties, null);
	}

	/** baseUrl 은 테스트에서 가짜 API 서버를 가리킬 때만 쓴다. null 이면 SDK 기본 주소. */
	ClaudeReceiptLlmClient(ClaudeProperties properties, String baseUrl) {
		this.properties = properties;
		if (properties.apiKey() == null || properties.apiKey().isBlank()) {
			log.warn("ANTHROPIC_API_KEY 가 없다. 영수증 추출 요청은 502 로 실패한다.");
			this.client = null;
		}
		else {
			AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
					.apiKey(properties.apiKey())
					.timeout(properties.timeout())
					.maxRetries(properties.maxRetries());
			if (baseUrl != null) {
				builder.baseUrl(baseUrl);
			}
			this.client = builder.build();
		}
	}

	@Override
	public String model() {
		return properties.model();
	}

	@Override
	public LlmResult extract(ImageInput image) {
		if (client == null) {
			throw new LlmCallException("API_KEY_MISSING");
		}
		MessageCreateParams params = MessageCreateParams.builder()
				.model(properties.model())
				.maxTokens(properties.maxTokens())
				.system(SYSTEM_PROMPT)
				.outputConfig(OutputConfig.builder().format(outputFormat).build())
				.addUserMessageOfContentBlockParams(List.of(
						ContentBlockParam.ofImage(ImageBlockParam.builder()
								.source(Base64ImageSource.builder()
										.mediaType(Base64ImageSource.MediaType.of(image.type().mediaType()))
										.data(Base64.getEncoder().encodeToString(image.data()))
										.build())
								.build()),
						ContentBlockParam.ofText(TextBlockParam.builder().text(USER_PROMPT).build())))
				.build();

		Message message;
		try {
			message = client.messages().create(params);
		}
		catch (AnthropicServiceException e) {
			// 예외 메시지에는 API 응답 내용이 들어 있을 수 있어 쓰지 않는다. 종류와 상태 코드만 남긴다.
			throw new LlmCallException(e.getClass().getSimpleName() + "(status=" + e.statusCode() + ")");
		}
		catch (AnthropicIoException e) {
			throw new LlmCallException(e.getClass().getSimpleName());
		}
		catch (AnthropicException e) {
			throw new LlmCallException(e.getClass().getSimpleName());
		}

		String text = message.content().stream()
				.flatMap(block -> block.text().stream())
				.map(TextBlock::text)
				.collect(Collectors.joining());
		String stopReason = message.stopReason().map(r -> r.asString()).orElse("unknown");
		return new LlmResult(text, stopReason, message.model().asString(),
				message.usage().inputTokens(), message.usage().outputTokens());
	}

	/** 모델 응답 JSON 스키마. 숫자 범위(minimum 등)는 구조화 출력이 지원하지 않아 코드에서 검증한다. */
	static JsonOutputFormat.Schema schema() {
		Map<String, Object> nullableString = Map.of("anyOf", List.of(Map.of("type", "string"), Map.of("type", "null")));
		Map<String, Object> nullableInteger = Map.of("anyOf", List.of(Map.of("type", "integer"), Map.of("type", "null")));
		Map<String, Object> item = Map.of(
				"type", "object",
				"additionalProperties", false,
				"required", List.of("name", "amount"),
				"properties", Map.of("name", Map.of("type", "string"), "amount", nullableInteger));
		Map<String, Object> properties = Map.of(
				"isReceipt", Map.of("type", "boolean"),
				"merchant", nullableString,
				"purchasedDate", Map.of("anyOf", List.of(Map.of("type", "string", "format", "date"), Map.of("type", "null"))),
				"totalAmount", nullableInteger,
				"category", Map.of("type", "string", "enum",
						Arrays.stream(ReceiptCategory.values()).map(Enum::name).toList()),
				"items", Map.of("type", "array", "items", item));
		return JsonOutputFormat.Schema.builder()
				.putAdditionalProperty("type", JsonValue.from("object"))
				.putAdditionalProperty("additionalProperties", JsonValue.from(false))
				.putAdditionalProperty("required", JsonValue.from(
						List.of("isReceipt", "merchant", "purchasedDate", "totalAmount", "category", "items")))
				.putAdditionalProperty("properties", JsonValue.from(properties))
				.build();
	}
}
