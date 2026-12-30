package com.receiptledger.receipt;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * @param maxImageSize 업로드 이미지 최대 크기. Claude API 의 이미지 한도는 base64 인코딩 후 10MB 이므로
 *                     원본 기준으로는 그 3/4 인 7.5MB 이하여야 한다.
 */
@ConfigurationProperties("receipt.extraction")
public record ReceiptExtractionProperties(DataSize maxImageSize) {
}
