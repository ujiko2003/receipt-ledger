package com.receiptledger.receipt;

import java.util.Arrays;

/**
 * 테스트용 이미지 바이트. 실제 영수증이 아니라 형식 판별에 필요한 앞부분 바이트만 맞춘 가짜 데이터다.
 */
final class TestImages {

	private TestImages() {
	}

	static byte[] jpeg() {
		return withHeader(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, 64);
	}

	static byte[] png() {
		return withHeader(new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A }, 64);
	}

	static byte[] webp() {
		return withHeader(new byte[] { 'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P' }, 64);
	}

	static byte[] gif() {
		return withHeader(new byte[] { 'G', 'I', 'F', '8', '9', 'a' }, 64);
	}

	static byte[] jpegOfSize(int size) {
		return withHeader(new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }, size);
	}

	private static byte[] withHeader(byte[] header, int size) {
		byte[] data = Arrays.copyOf(header, Math.max(size, header.length));
		return data;
	}
}
