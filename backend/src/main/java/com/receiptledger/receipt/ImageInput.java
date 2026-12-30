package com.receiptledger.receipt;

/**
 * 형식 확인을 마친 업로드 이미지.
 */
public record ImageInput(byte[] data, ImageType type) {
}
