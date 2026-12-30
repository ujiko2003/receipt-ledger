package com.receiptledger.receipt;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 모델 원문 응답을 믿지 않고 형식·값을 검증한다. 통과한 것만 {@link Valid} 로 돌려준다.
 * 실패 사유(reason)에는 필드 이름과 규칙만 쓰고, 모델이 낸 값은 넣지 않는다 (응답 본문·로그에 원문이 새지 않게).
 */
@Component
public class ReceiptResponseParser {

	static final String ITEMS_SUM_MISMATCH = "품목 합계가 총액과 다름";

	private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
	private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
			.withResolverStyle(ResolverStyle.STRICT);

	private final ObjectMapper objectMapper;
	private final Clock clock;

	public ReceiptResponseParser(ObjectMapper objectMapper, Clock clock) {
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	public sealed interface ParseResult permits Valid, NotAReceipt, Invalid {
	}

	public record Valid(ExtractedReceipt receipt) implements ParseResult {
	}

	public record NotAReceipt() implements ParseResult {
	}

	public record Invalid(String reason) implements ParseResult {
	}

	public ParseResult parse(String text) {
		JsonNode root;
		try {
			root = objectMapper.readTree(text);
		}
		catch (JacksonException e) {
			return new Invalid("응답이 JSON 이 아님");
		}
		if (root == null || !root.isObject()) {
			return new Invalid("응답이 JSON 객체가 아님");
		}
		try {
			return parseObject(root);
		}
		catch (ValidationFailure e) {
			return new Invalid(e.getMessage());
		}
	}

	private ParseResult parseObject(JsonNode root) {
		JsonNode isReceipt = required(root, "isReceipt");
		if (!isReceipt.isBoolean()) {
			throw new ValidationFailure("isReceipt: 참/거짓 값이 아님");
		}
		if (!isReceipt.booleanValue()) {
			return new NotAReceipt();
		}

		String merchant = optionalString(root, "merchant");
		LocalDate purchasedDate = purchasedDate(root);
		Long totalAmount = totalAmount(root);
		ReceiptCategory category = category(root);
		List<ReceiptItem> items = items(root);

		List<String> warnings = new ArrayList<>();
		if (totalAmount != null && !items.isEmpty() && items.stream().allMatch(i -> i.amount() != null)) {
			long sum = items.stream().mapToLong(ReceiptItem::amount).sum();
			if (sum != totalAmount) {
				warnings.add(ITEMS_SUM_MISMATCH);
			}
		}
		return new Valid(new ExtractedReceipt(merchant, purchasedDate, totalAmount, category, items, warnings));
	}

	private LocalDate purchasedDate(JsonNode root) {
		JsonNode node = required(root, "purchasedDate");
		if (node.isNull()) {
			return null;
		}
		if (!node.isString() || !ISO_DATE.matcher(node.stringValue()).matches()) {
			throw new ValidationFailure("purchasedDate: YYYY-MM-DD 형식이 아님");
		}
		LocalDate date;
		try {
			date = LocalDate.parse(node.stringValue(), STRICT_DATE);
		}
		catch (DateTimeParseException e) {
			throw new ValidationFailure("purchasedDate: 존재하지 않는 날짜");
		}
		if (date.isAfter(LocalDate.now(clock))) {
			throw new ValidationFailure("purchasedDate: 미래 날짜");
		}
		return date;
	}

	private Long totalAmount(JsonNode root) {
		JsonNode node = required(root, "totalAmount");
		if (node.isNull()) {
			return null;
		}
		if (!isWholeNumber(node)) {
			throw new ValidationFailure("totalAmount: 정수가 아님");
		}
		long value = node.longValue();
		if (value <= 0) {
			throw new ValidationFailure("totalAmount: 0 이하");
		}
		return value;
	}

	private ReceiptCategory category(JsonNode root) {
		JsonNode node = required(root, "category");
		if (!node.isString()) {
			throw new ValidationFailure("category: 값이 없거나 문자열이 아님");
		}
		return Arrays.stream(ReceiptCategory.values())
				.filter(c -> c.name().equals(node.stringValue()))
				.findFirst()
				.orElseThrow(() -> new ValidationFailure("category: 허용된 분류 8개 밖의 값"));
	}

	private List<ReceiptItem> items(JsonNode root) {
		JsonNode node = required(root, "items");
		if (!node.isArray()) {
			throw new ValidationFailure("items: 배열이 아님");
		}
		List<ReceiptItem> items = new ArrayList<>();
		for (JsonNode item : node) {
			if (!item.isObject()) {
				throw new ValidationFailure("items: 객체가 아닌 항목");
			}
			JsonNode name = item.get("name");
			if (name == null || !name.isString()) {
				throw new ValidationFailure("items: 품목 이름이 문자열이 아님");
			}
			JsonNode amount = item.get("amount");
			Long amountValue = null;
			if (amount != null && !amount.isNull()) {
				if (!isWholeNumber(amount)) {
					throw new ValidationFailure("items: 품목 금액이 정수가 아님");
				}
				amountValue = amount.longValue();
			}
			items.add(new ReceiptItem(name.stringValue(), amountValue));
		}
		return List.copyOf(items);
	}

	private static String optionalString(JsonNode root, String field) {
		JsonNode node = required(root, field);
		if (node.isNull()) {
			return null;
		}
		if (!node.isString()) {
			throw new ValidationFailure(field + ": 문자열이 아님");
		}
		return node.stringValue();
	}

	private static JsonNode required(JsonNode root, String field) {
		JsonNode node = root.get(field);
		if (node == null) {
			throw new ValidationFailure(field + ": 필드 없음");
		}
		return node;
	}

	/** 12500 은 통과, 12500.5·"12500"·true 는 실패. long 범위를 넘는 수도 실패. */
	private static boolean isWholeNumber(JsonNode node) {
		return node.isIntegralNumber() && node.canConvertToLong();
	}

	private static final class ValidationFailure extends RuntimeException {

		ValidationFailure(String reason) {
			super(reason, null, false, false);
		}
	}
}
