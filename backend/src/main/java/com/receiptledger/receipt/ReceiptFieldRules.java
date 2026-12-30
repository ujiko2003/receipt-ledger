package com.receiptledger.receipt;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

/**
 * 날짜·금액·분류 값 규칙. 모델 응답 검증({@link ReceiptResponseParser})과 저장 요청 검증({@link ReceiptSaveRequestParser})이
 * 같은 규칙을 쓴다. 위반하면 {@link RuleViolation} 에 규칙 이름만 담는다 (값은 담지 않는다).
 */
final class ReceiptFieldRules {

	static final String NOT_STRING = "문자열이 아님";
	static final String NOT_DATE_FORMAT = "YYYY-MM-DD 형식이 아님";
	static final String NO_SUCH_DATE = "존재하지 않는 날짜";
	static final String FUTURE_DATE = "미래 날짜";
	static final String NOT_INTEGER = "정수가 아님";
	static final String NOT_POSITIVE = "0 이하";
	static final String UNKNOWN_CATEGORY = "허용된 분류 8개 밖의 값";

	private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
	private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
			.withResolverStyle(ResolverStyle.STRICT);

	private ReceiptFieldRules() {
	}

	/** YYYY-MM-DD, 실제 있는 날짜, 오늘(clock 기준) 이전 */
	static LocalDate date(JsonNode node, Clock clock) {
		if (!node.isString() || !ISO_DATE.matcher(node.stringValue()).matches()) {
			throw new RuleViolation(NOT_DATE_FORMAT);
		}
		LocalDate date;
		try {
			date = LocalDate.parse(node.stringValue(), STRICT_DATE);
		}
		catch (DateTimeParseException e) {
			throw new RuleViolation(NO_SUCH_DATE);
		}
		if (date.isAfter(LocalDate.now(clock))) {
			throw new RuleViolation(FUTURE_DATE);
		}
		return date;
	}

	/** 0 보다 큰 정수 */
	static long totalAmount(JsonNode node) {
		long value = wholeNumber(node);
		if (value <= 0) {
			throw new RuleViolation(NOT_POSITIVE);
		}
		return value;
	}

	/** 12500 은 통과, 12500.5·"12500"·true 는 실패. long 범위를 넘는 수도 실패. */
	static long wholeNumber(JsonNode node) {
		if (!node.isIntegralNumber() || !node.canConvertToLong()) {
			throw new RuleViolation(NOT_INTEGER);
		}
		return node.longValue();
	}

	/** 고정 분류 8개 중 하나 (문자열이 아닌 경우는 호출하는 쪽이 따로 판단한다) */
	static ReceiptCategory category(String value) {
		return Arrays.stream(ReceiptCategory.values())
				.filter(c -> c.name().equals(value))
				.findFirst()
				.orElseThrow(() -> new RuleViolation(UNKNOWN_CATEGORY));
	}

	static final class RuleViolation extends RuntimeException {

		RuleViolation(String rule) {
			super(rule, null, false, false);
		}

		String rule() {
			return getMessage();
		}
	}
}
