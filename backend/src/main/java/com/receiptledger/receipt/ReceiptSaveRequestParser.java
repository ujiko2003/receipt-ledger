package com.receiptledger.receipt;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.receiptledger.receipt.ReceiptFieldRules.RuleViolation;

/**
 * 저장 요청(확정값)을 검증한다. 틀린 필드를 모두 모아 {@link InvalidSaveRequestException} 으로 알린다.
 * 날짜·총액·분류는 필수이고 규칙은 추출 검증과 같다 ({@link ReceiptFieldRules}). 가게와 품목은 비어도 된다.
 * 요청에 AI 값이 들어 있어도 읽지 않는다. AI 값은 서버가 추출할 때 보관한 것을 쓴다.
 */
@Component
public class ReceiptSaveRequestParser {

	static final String REQUIRED = "필수";
	static final String NOT_UUID = "UUID 형식이 아님";
	static final String NOT_ARRAY = "배열이 아님";
	static final String NOT_OBJECT = "객체가 아님";
	static final String NOT_JSON_OBJECT = "JSON 객체가 아님";

	private static final Pattern UUID_FORMAT = Pattern
			.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

	private final ObjectMapper objectMapper;
	private final Clock clock;

	public ReceiptSaveRequestParser(ObjectMapper objectMapper, Clock clock) {
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	public ConfirmedReceipt parse(String body) {
		JsonNode root;
		try {
			root = objectMapper.readTree(body);
		}
		catch (JacksonException e) {
			throw new InvalidSaveRequestException(Map.of("body", NOT_JSON_OBJECT));
		}
		if (root == null || !root.isObject()) {
			throw new InvalidSaveRequestException(Map.of("body", NOT_JSON_OBJECT));
		}

		Map<String, String> errors = new LinkedHashMap<>();
		UUID extractionId = member(errors, "extractionId", root, true, this::extractionId);
		String merchant = member(errors, "merchant", root, false, ReceiptSaveRequestParser::merchant);
		LocalDate purchasedDate = member(errors, "purchasedDate", root, true, node -> ReceiptFieldRules.date(node, clock));
		Long totalAmount = member(errors, "totalAmount", root, true, ReceiptFieldRules::totalAmount);
		ReceiptCategory category = member(errors, "category", root, true, ReceiptSaveRequestParser::category);
		List<ReceiptItem> items = items(errors, root.get("items"));

		if (!errors.isEmpty()) {
			throw new InvalidSaveRequestException(errors);
		}
		return new ConfirmedReceipt(extractionId, merchant, purchasedDate, totalAmount, category, items);
	}

	private UUID extractionId(JsonNode node) {
		if (!node.isString() || !UUID_FORMAT.matcher(node.stringValue()).matches()) {
			throw new RuleViolation(NOT_UUID);
		}
		return UUID.fromString(node.stringValue());
	}

	/** 공백만 있으면 비어 있는 것으로 본다 */
	private static String merchant(JsonNode node) {
		if (!node.isString()) {
			throw new RuleViolation(ReceiptFieldRules.NOT_STRING);
		}
		String value = node.stringValue().strip();
		return value.isEmpty() ? null : value;
	}

	private static ReceiptCategory category(JsonNode node) {
		if (!node.isString()) {
			throw new RuleViolation(ReceiptFieldRules.NOT_STRING);
		}
		return ReceiptFieldRules.category(node.stringValue());
	}

	private static List<ReceiptItem> items(Map<String, String> errors, JsonNode node) {
		if (node == null || node.isNull()) {
			return List.of();
		}
		if (!node.isArray()) {
			errors.put("items", NOT_ARRAY);
			return List.of();
		}
		List<ReceiptItem> items = new ArrayList<>();
		for (int i = 0; i < node.size(); i++) {
			JsonNode item = node.get(i);
			String prefix = "items[" + i + "]";
			if (!item.isObject()) {
				errors.put(prefix, NOT_OBJECT);
				continue;
			}
			String name = field(errors, prefix + ".name", item.get("name"), true, ReceiptSaveRequestParser::itemName);
			// 할인 줄이 있어 품목 금액은 음수도 받는다
			Long amount = field(errors, prefix + ".amount", item.get("amount"), false, ReceiptFieldRules::wholeNumber);
			items.add(new ReceiptItem(name, amount));
		}
		return List.copyOf(items);
	}

	private static String itemName(JsonNode node) {
		if (!node.isString()) {
			throw new RuleViolation(ReceiptFieldRules.NOT_STRING);
		}
		String value = node.stringValue().strip();
		if (value.isEmpty()) {
			throw new RuleViolation(REQUIRED);
		}
		return value;
	}

	private static <T> T member(Map<String, String> errors, String name, JsonNode root, boolean required,
			Rule<T> rule) {
		return field(errors, name, root.get(name), required, rule);
	}

	/** 값이 없거나 null 이면 필수일 때만 오류. 규칙 위반은 errors 에 모으고 null 을 돌려준다. */
	private static <T> T field(Map<String, String> errors, String name, JsonNode node, boolean required, Rule<T> rule) {
		if (node == null || node.isNull()) {
			if (required) {
				errors.put(name, REQUIRED);
			}
			return null;
		}
		try {
			return rule.apply(node);
		}
		catch (RuleViolation e) {
			errors.put(name, e.rule());
			return null;
		}
	}

	@FunctionalInterface
	private interface Rule<T> {

		T apply(JsonNode node);
	}

	public static class InvalidSaveRequestException extends RuntimeException {

		private final Map<String, String> fieldErrors;

		InvalidSaveRequestException(Map<String, String> fieldErrors) {
			super("저장 요청 검증 실패 " + fieldErrors.keySet());
			// 요청 필드 순서대로 응답에 나오게 순서를 유지한다
			this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
		}

		public Map<String, String> fieldErrors() {
			return fieldErrors;
		}
	}
}
