package com.receiptledger.receipt;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

import org.springframework.core.io.ClassPathResource;

/**
 * 실제 Claude API 대신 저장된 응답을 순서대로 돌려준다.
 */
class FakeReceiptLlmClient implements ReceiptLlmClient {

	static final String MODEL = "fake-model";

	private final Deque<Supplier<LlmResult>> responses = new ArrayDeque<>();
	private int calls;

	FakeReceiptLlmClient thenRespondWith(String resourceName) {
		String text = readResource(resourceName);
		responses.add(() -> new LlmResult(text, "end_turn", MODEL, 1200, 150));
		return this;
	}

	FakeReceiptLlmClient thenRespondWithStopReason(String stopReason) {
		responses.add(() -> new LlmResult("", stopReason, MODEL, 1200, 0));
		return this;
	}

	FakeReceiptLlmClient thenFail(String errorType) {
		responses.add(() -> {
			throw new LlmCallException(errorType);
		});
		return this;
	}

	void reset() {
		responses.clear();
		calls = 0;
	}

	int calls() {
		return calls;
	}

	@Override
	public String model() {
		return MODEL;
	}

	@Override
	public LlmResult extract(ImageInput image) {
		calls++;
		Supplier<LlmResult> next = responses.poll();
		if (next == null) {
			throw new IllegalStateException("준비된 가짜 응답이 없다 (호출 " + calls + "번째)");
		}
		return next.get();
	}

	static String readResource(String name) {
		try {
			return new ClassPathResource("fake-claude/" + name).getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
