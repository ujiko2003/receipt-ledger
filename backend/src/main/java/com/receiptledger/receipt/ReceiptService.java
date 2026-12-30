package com.receiptledger.receipt;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.receiptledger.receipt.ReceiptRepository.StoredImage;
import com.receiptledger.receipt.ReceiptRepository.StoredReceipt;

/**
 * 확정값으로 영수증을 만들고 조회한다. AI 값은 추출 기록(서버 보관값)과 연결해 둔다.
 */
@Service
public class ReceiptService {

	private final ReceiptRepository repository;
	private final Clock clock;

	public ReceiptService(ReceiptRepository repository, Clock clock) {
		this.repository = repository;
		this.clock = clock;
	}

	/**
	 * @throws ExtractionNotFoundException 없는 추출 기록
	 * @throws AlreadySavedException 이 추출로 이미 저장한 영수증이 있음
	 */
	@Transactional
	public long save(ConfirmedReceipt receipt) {
		if (!repository.extractionExists(receipt.extractionId())) {
			throw new ExtractionNotFoundException();
		}
		try {
			return repository.insertReceipt(receipt, OffsetDateTime.now(clock));
		}
		catch (DuplicateKeyException e) {
			throw new AlreadySavedException();
		}
	}

	public Optional<StoredReceipt> find(long id) {
		return repository.findReceipt(id).map(r -> r.withCreatedAt(r.createdAt().atZoneSameInstant(clock.getZone()).toOffsetDateTime()));
	}

	public Optional<StoredImage> findImage(long id) {
		return repository.findImage(id);
	}

	public static class ExtractionNotFoundException extends RuntimeException {

		ExtractionNotFoundException() {
			super("추출 기록 없음");
		}
	}

	public static class AlreadySavedException extends RuntimeException {

		AlreadySavedException() {
			super("이미 저장된 추출");
		}
	}
}
