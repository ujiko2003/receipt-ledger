package com.receiptledger.receipt;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.stereotype.Component;

/**
 * 추출이 성공하면 사진 원본과 AI 가 뽑은 값을 저장 요청 전까지 보관한다.
 * 저장 요청은 여기서 돌려준 id 로 이 기록을 가리킨다.
 */
@Component
public class ReceiptExtractionRecorder {

	private final ReceiptImageStore imageStore;
	private final ReceiptRepository repository;
	private final Clock clock;

	public ReceiptExtractionRecorder(ReceiptImageStore imageStore, ReceiptRepository repository, Clock clock) {
		this.imageStore = imageStore;
		this.repository = repository;
		this.clock = clock;
	}

	public UUID record(ImageInput image, ExtractionOutcome outcome) {
		String imagePath = imageStore.save(image);
		UUID id = UUID.randomUUID();
		try {
			repository.insertExtraction(id, imagePath, image.type(), outcome, OffsetDateTime.now(clock));
		}
		catch (RuntimeException e) {
			imageStore.deleteQuietly(imagePath);
			throw e;
		}
		return id;
	}
}
