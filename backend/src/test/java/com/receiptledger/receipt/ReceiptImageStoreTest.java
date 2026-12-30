package com.receiptledger.receipt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 영수증 사진 원본 저장. 폴더는 RECEIPT_IMAGE_DIR (테스트에서는 임시 폴더).
 */
class ReceiptImageStoreTest {

	@TempDir
	Path tempDir;

	@Test
	void savesWithServerGeneratedNameAndReadsBackByRelativePath() throws IOException {
		ReceiptImageStore store = new ReceiptImageStore(new ReceiptStorageProperties(tempDir.toString()));

		String relativePath = store.save(new ImageInput(TestImages.png(), ImageType.PNG));

		assertThat(relativePath).matches("[0-9a-f-]{36}\\.png");
		assertThat(Path.of(relativePath).isAbsolute()).isFalse();
		assertThat(Files.readAllBytes(tempDir.resolve(relativePath))).isEqualTo(TestImages.png());
		assertThat(store.read(relativePath)).isEqualTo(TestImages.png());
	}

	@Test
	void eachSaveGetsNewName() {
		ReceiptImageStore store = new ReceiptImageStore(new ReceiptStorageProperties(tempDir.toString()));

		String first = store.save(new ImageInput(TestImages.jpeg(), ImageType.JPEG));
		String second = store.save(new ImageInput(TestImages.jpeg(), ImageType.JPEG));

		assertThat(first).endsWith(".jpg").isNotEqualTo(second);
	}

	@Test
	void createsMissingFolder() {
		Path dir = tempDir.resolve("a/b/images");

		new ReceiptImageStore(new ReceiptStorageProperties(dir.toString()));

		assertThat(dir).isDirectory();
	}

	@Test
	void missingSettingFailsStartup() {
		assertThatThrownBy(() -> new ReceiptImageStore(new ReceiptStorageProperties("")))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("RECEIPT_IMAGE_DIR");
		assertThatThrownBy(() -> new ReceiptImageStore(new ReceiptStorageProperties(null)))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("RECEIPT_IMAGE_DIR");
	}

	@Test
	void relativeSettingFailsStartup() {
		assertThatThrownBy(() -> new ReceiptImageStore(new ReceiptStorageProperties("receipt-images")))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("절대 경로");
		assertThatThrownBy(() -> new ReceiptImageStore(new ReceiptStorageProperties("~/receipt-data")))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("절대 경로");
	}

	@Test
	void unwritableFolderFailsStartup() throws IOException {
		Path dir = Files.createDirectory(tempDir.resolve("read-only"));
		Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-xr-xr-x"));
		try {
			assertThatThrownBy(() -> new ReceiptImageStore(new ReceiptStorageProperties(dir.toString())))
					.isInstanceOf(IllegalStateException.class).hasMessageContaining("쓸 수 없");
		}
		finally {
			Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x"));
		}
	}

	@Test
	void pathOutsideFolderIsNotRead() {
		ReceiptImageStore store = new ReceiptImageStore(new ReceiptStorageProperties(tempDir.resolve("images").toString()));

		assertThatThrownBy(() -> store.read("../secret.jpg")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.read("/etc/hosts")).isInstanceOf(IllegalArgumentException.class);
	}
}
