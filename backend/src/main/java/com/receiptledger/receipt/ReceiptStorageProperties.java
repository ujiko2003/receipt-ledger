package com.receiptledger.receipt;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param imageDir 영수증 사진 원본 폴더의 절대 경로 (환경 변수 RECEIPT_IMAGE_DIR). 레포 밖에 둔다.
 */
@ConfigurationProperties("receipt.storage")
public record ReceiptStorageProperties(String imageDir) {
}
