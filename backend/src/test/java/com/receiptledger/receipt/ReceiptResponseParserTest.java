package com.receiptledger.receipt;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.receiptledger.receipt.ReceiptResponseParser.Invalid;
import com.receiptledger.receipt.ReceiptResponseParser.NotAReceipt;
import com.receiptledger.receipt.ReceiptResponseParser.ParseResult;
import com.receiptledger.receipt.ReceiptResponseParser.Valid;

import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ReceiptResponseParserTest {

	/** 서울 기준 2026-12-29 10:00 */
	static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-29T01:00:00Z"), ZoneId.of("Asia/Seoul"));

	final ReceiptResponseParser parser = new ReceiptResponseParser(JsonMapper.builder().build(), CLOCK);

	@Test
	void validResponse() {
		ParseResult result = parser.parse(FakeReceiptLlmClient.readResource("valid.json"));

		assertThat(result).isInstanceOf(Valid.class);
		ExtractedReceipt receipt = ((Valid) result).receipt();
		assertThat(receipt.merchant()).isEqualTo("테스트 카페");
		assertThat(receipt.purchasedDate()).isEqualTo(LocalDate.of(2026, 12, 20));
		assertThat(receipt.totalAmount()).isEqualTo(9000L);
		assertThat(receipt.category()).isEqualTo(ReceiptCategory.CAFE_SNACK);
		assertThat(receipt.items()).containsExactly(new ReceiptItem("아메리카노", 4500L), new ReceiptItem("카페라테", 4500L));
		assertThat(receipt.warnings()).isEmpty();
	}

	@Test
	void unreadableFieldsMayBeNull() {
		ParseResult result = parser.parse(json("null", "null", "null", "\"ETC\"", "[]"));

		assertThat(result).isInstanceOf(Valid.class);
		ExtractedReceipt receipt = ((Valid) result).receipt();
		assertThat(receipt.merchant()).isNull();
		assertThat(receipt.purchasedDate()).isNull();
		assertThat(receipt.totalAmount()).isNull();
	}

	@Test
	void notJson() {
		assertInvalid(parser.parse(FakeReceiptLlmClient.readResource("broken.txt")), "JSON");
		assertInvalid(parser.parse("죄송하지만 읽을 수 없습니다."), "JSON");
		assertInvalid(parser.parse("[]"), "JSON");
	}

	@Test
	void notAReceipt() {
		assertThat(parser.parse(FakeReceiptLlmClient.readResource("not-receipt.json"))).isInstanceOf(NotAReceipt.class);
	}

	@Test
	void categoryOutsideAllowedValues() {
		assertInvalid(parser.parse(FakeReceiptLlmClient.readResource("invalid-category.json")), "category");
		assertInvalid(parser.parse(json("\"가게\"", "\"2026-12-01\"", "1000", "null", "[]")), "category");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-500", "12500.5", "\"12500\"", "true" })
	void totalAmountMustBePositiveInteger(String total) {
		assertInvalid(parser.parse(json("\"가게\"", "\"2026-12-01\"", total, "\"FOOD\"", "[]")), "totalAmount");
	}

	@ParameterizedTest
	@ValueSource(strings = { "\"2026/12/01\"", "\"2026-13-01\"", "\"2026-02-30\"", "\"20261201\"", "123" })
	void dateMustBeIsoFormat(String date) {
		assertInvalid(parser.parse(json("\"가게\"", date, "1000", "\"FOOD\"", "[]")), "purchasedDate");
	}

	@Test
	void dateMustNotBeInFuture() {
		assertThat(parser.parse(json("\"가게\"", "\"2026-12-29\"", "1000", "\"FOOD\"", "[]"))).isInstanceOf(Valid.class);
		assertInvalid(parser.parse(json("\"가게\"", "\"2026-12-30\"", "1000", "\"FOOD\"", "[]")), "purchasedDate");
	}

	@Test
	void itemsSumMismatchIsWarningNotFailure() {
		ParseResult result = parser.parse(FakeReceiptLlmClient.readResource("items-mismatch.json"));

		assertThat(result).isInstanceOf(Valid.class);
		assertThat(((Valid) result).receipt().warnings()).containsExactly("품목 합계가 총액과 다름");
	}

	@Test
	void itemAmountMustBeIntegerOrNull() {
		assertInvalid(parser.parse(json("\"가게\"", "\"2026-12-01\"", "1000", "\"FOOD\"",
				"[{\"name\":\"김밥\",\"amount\":1000.5}]")), "items");
		ParseResult withNullAmount = parser.parse(json("\"가게\"", "\"2026-12-01\"", "1000", "\"FOOD\"",
				"[{\"name\":\"김밥\",\"amount\":null}]"));
		assertThat(withNullAmount).isInstanceOf(Valid.class);
		// 금액을 모르는 품목이 있으면 합계를 비교할 수 없으므로 경고하지 않는다
		assertThat(((Valid) withNullAmount).receipt().warnings()).isEmpty();
	}

	private static String json(String merchant, String date, String total, String category, String items) {
		return """
				{"isReceipt":true,"merchant":%s,"purchasedDate":%s,"totalAmount":%s,"category":%s,"items":%s}
				""".formatted(merchant, date, total, category, items);
	}

	private static void assertInvalid(ParseResult result, String reasonContains) {
		assertThat(result).isInstanceOf(Invalid.class);
		assertThat(((Invalid) result).reason()).contains(reasonContains);
	}
}
