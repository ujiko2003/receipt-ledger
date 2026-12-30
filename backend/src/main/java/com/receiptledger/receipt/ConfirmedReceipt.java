package com.receiptledger.receipt;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 사람이 확인·수정한 값(확정값). 검증을 통과한 것만 만든다. 가게만 null 일 수 있다.
 */
public record ConfirmedReceipt(UUID extractionId, String merchant, LocalDate purchasedDate, long totalAmount,
		ReceiptCategory category, List<ReceiptItem> items) {
}
