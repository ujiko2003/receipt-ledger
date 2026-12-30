package com.receiptledger.receipt;

/**
 * 품목 한 줄. 금액을 읽을 수 없으면 amount 는 null.
 */
public record ReceiptItem(String name, Long amount) {
}
