package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.product.service.DevCatalogInitializer;
import com.shop.domain.product.support.ClassPathImageFile;
import com.shop.domain.product.support.ImageFileValidator;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * dev 시연 데이터용 예시 이미지 (src/main/resources/sample-images).
 * 33장 모두 AI로 생성한 예시 사진(jpg, 600×600). 파일 번호는 ① 대표 컷, ② 디테일 컷, ③ 사용 장면 컷이고,
 * 시드(DevCatalogInitializer)는 ③ → ① → ② 순서로 등록해 ③이 썸네일이 된다.
 */
class SampleImageResourceTest {

    static final List<String> KEYS = List.of("figure", "game", "stand", "shoes", "denim",
            "sunscreen", "cream", "pot", "coffee", "speaker", "tumbler");

    /** 600×600·품질 75로 줄이고, 120KB를 넘는 사진(질감이 많은 컷)만 품질 55~70으로 다시 저장해 장당 18~126KB. 여유를 두고 150KB */
    static final long MAX_JPG_BYTES = 150 * 1024;

    static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    @Test
    @DisplayName("상품 11개 × 3장 = 33장, 모두 {키}-1~3.jpg, 다른 파일(코드 생성 png 등) 없음")
    void fileNames() throws IOException {
        List<String> names = Arrays.stream(resources()).map(Resource::getFilename).toList();
        List<String> expected = KEYS.stream()
                .flatMap(key -> IntStream.rangeClosed(1, 3).mapToObj(i -> key + "-" + i + ".jpg"))
                .toList();

        assertThat(names).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    @DisplayName("시드가 읽는 경로(③ → ① → ② 순서)에 상품마다 3장이 모두 있다")
    void seedPathsExist() {
        assertThat(DevCatalogInitializer.IMAGE_ORDER).containsExactly(3, 1, 2);
        for (String key : KEYS) {
            for (int number : DevCatalogInitializer.IMAGE_ORDER) {
                String path = DevCatalogInitializer.sampleImagePath(key, number);
                assertThat(ClassPathImageFile.exists(path)).as(path).isTrue();
            }
        }
    }

    @Test
    @DisplayName("모두 600×600 JPEG(시그니처 확인), 150KB 이하")
    void formatSizeAndBytes() throws IOException {
        for (Resource resource : resources()) {
            String name = resource.getFilename();
            assertThat(resource.contentLength()).as(name).isPositive().isLessThanOrEqualTo(MAX_JPG_BYTES);
            try (InputStream in = resource.getInputStream()) {
                assertThat(in.readNBytes(JPEG_SIGNATURE.length)).as(name).containsExactly(JPEG_SIGNATURE);
            }
            try (InputStream in = resource.getInputStream()) {
                BufferedImage image = ImageIO.read(in);
                assertThat(image).as(name).isNotNull();
                assertThat(image.getWidth()).as(name).isEqualTo(600);
                assertThat(image.getHeight()).as(name).isEqualTo(600);
            }
        }
    }

    @Test
    @DisplayName("시드가 쓰는 ClassPathImageFile로 감싸면 업로드 검사(확장자·Content-Type·시그니처)를 통과한다")
    void passesUploadValidation() throws IOException {
        for (Resource resource : resources()) {
            String name = resource.getFilename();
            ClassPathImageFile file = ClassPathImageFile.of("sample-images/" + name);
            assertThat(file.getContentType()).as(name).isEqualTo("image/jpeg");
            assertThat(ImageFileValidator.validate(file, name).extension()).as(name).isEqualTo("jpg");
        }
    }

    private static Resource[] resources() throws IOException {
        return new PathMatchingResourcePatternResolver().getResources("classpath:sample-images/*");
    }
}
