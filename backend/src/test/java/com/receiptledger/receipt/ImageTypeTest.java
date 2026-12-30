package com.receiptledger.receipt;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageTypeTest {

	@Test
	void detectsSupportedTypesFromLeadingBytes() {
		assertThat(ImageType.detect(TestImages.jpeg())).contains(ImageType.JPEG);
		assertThat(ImageType.detect(TestImages.png())).contains(ImageType.PNG);
		assertThat(ImageType.detect(TestImages.webp())).contains(ImageType.WEBP);
	}

	@Test
	void rejectsOtherTypes() {
		assertThat(ImageType.detect(TestImages.gif())).isEmpty();
		assertThat(ImageType.detect("hello".getBytes())).isEmpty();
		assertThat(ImageType.detect(new byte[0])).isEmpty();
	}
}
