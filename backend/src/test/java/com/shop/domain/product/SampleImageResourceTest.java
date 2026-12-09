package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/** dev 시연 데이터용 예시 이미지 (src/main/resources/sample-images, 생성기 backend/tools/SampleImageGenerator.java) */
class SampleImageResourceTest {

    static final List<String> KEYS = List.of("figure", "game", "stand", "shoes", "denim",
            "sunscreen", "cream", "pot", "coffee", "speaker", "tumbler");
    static final long MAX_BYTES = 30 * 1024;

    @Test
    @DisplayName("상품 11개 × 3장 = 33장, 파일 이름은 {키}-1~3.png, 다른 파일 없음")
    void fileNames() throws IOException {
        List<String> expected = KEYS.stream()
                .flatMap(key -> java.util.stream.IntStream.rangeClosed(1, 3).mapToObj(i -> key + "-" + i + ".png"))
                .toList();
        assertThat(Arrays.stream(resources()).map(Resource::getFilename).toList())
                .containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    @DisplayName("모두 600×600 PNG, 장당 30KB 이하")
    void pngSizeAndBytes() throws IOException {
        for (Resource resource : resources()) {
            assertThat(resource.contentLength()).as(resource.getFilename()).isPositive().isLessThanOrEqualTo(MAX_BYTES);
            try (InputStream in = resource.getInputStream()) {
                byte[] head = in.readNBytes(8);
                assertThat(head).as(resource.getFilename())
                        .containsExactly(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
            }
            try (InputStream in = resource.getInputStream()) {
                BufferedImage image = ImageIO.read(in);
                assertThat(image.getWidth()).as(resource.getFilename()).isEqualTo(600);
                assertThat(image.getHeight()).as(resource.getFilename()).isEqualTo(600);
            }
        }
    }

    private static Resource[] resources() throws IOException {
        return new PathMatchingResourcePatternResolver().getResources("classpath:sample-images/*");
    }
}
