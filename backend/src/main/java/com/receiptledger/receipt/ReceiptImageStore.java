package com.receiptledger.receipt;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 영수증 사진 원본을 RECEIPT_IMAGE_DIR 에 저장하고 읽는다.
 * 파일 이름은 서버가 만든다 (UUID + 형식별 확장자). 업로드 파일 이름은 경로에 쓰지 않는다.
 * 폴더 설정이 없거나, 절대 경로가 아니거나, 쓸 수 없으면 생성자에서 실패해 앱이 시작되지 않는다.
 */
@Component
public class ReceiptImageStore {

	private static final Logger log = LoggerFactory.getLogger(ReceiptImageStore.class);

	private final Path root;

	public ReceiptImageStore(ReceiptStorageProperties properties) {
		String dir = properties.imageDir();
		if (dir == null || dir.isBlank()) {
			throw new IllegalStateException("RECEIPT_IMAGE_DIR 이 설정되지 않았다. 레포 밖 사진 폴더의 절대 경로를 넣는다.");
		}
		Path path = Path.of(dir);
		if (!path.isAbsolute()) {
			throw new IllegalStateException("RECEIPT_IMAGE_DIR 은 절대 경로여야 한다 (~ 는 펼쳐지지 않는다): " + dir);
		}
		try {
			Files.createDirectories(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("RECEIPT_IMAGE_DIR 폴더를 만들 수 없다: " + dir, e);
		}
		if (!Files.isWritable(path)) {
			throw new IllegalStateException("RECEIPT_IMAGE_DIR 폴더에 쓸 수 없다: " + dir);
		}
		this.root = path.normalize();
	}

	/** 저장하고 폴더 기준 상대 경로를 돌려준다. */
	public String save(ImageInput image) {
		String name = UUID.randomUUID() + "." + extension(image.type());
		try {
			Files.write(root.resolve(name), image.data(), StandardOpenOption.CREATE_NEW);
		}
		catch (IOException e) {
			throw new UncheckedIOException("사진을 저장하지 못했다", e);
		}
		return name;
	}

	/**
	 * @throws IllegalArgumentException 폴더 밖을 가리키는 경로
	 * @throws java.nio.file.NoSuchFileException 파일이 없을 때
	 */
	public byte[] read(String relativePath) throws IOException {
		return Files.readAllBytes(resolve(relativePath));
	}

	/** 저장 직후 뒤 단계가 실패했을 때 되돌리는 용도. 실패해도 예외를 던지지 않는다. */
	void deleteQuietly(String relativePath) {
		try {
			Files.deleteIfExists(resolve(relativePath));
		}
		catch (IOException | RuntimeException e) {
			log.warn("사진 파일을 지우지 못했다 path={} error={}", relativePath, e.getClass().getSimpleName());
		}
	}

	private Path resolve(String relativePath) {
		Path path = root.resolve(relativePath).normalize();
		if (Path.of(relativePath).isAbsolute() || !path.startsWith(root) || path.equals(root)) {
			throw new IllegalArgumentException("사진 폴더 밖의 경로");
		}
		return path;
	}

	private static String extension(ImageType type) {
		return switch (type) {
			case JPEG -> "jpg";
			case PNG -> "png";
			case WEBP -> "webp";
		};
	}
}
