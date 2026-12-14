package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.product.support.ClassPathImageFile;
import com.shop.domain.product.support.ImageFileValidator;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * dev 시연 데이터용 예시 이미지 (src/main/resources/sample-images).
 * 실제 사진(무료 사진 사이트 출처)은 jpg, 사진이 없거나 브랜드 로고·캐릭터가 보여 뺀 자리는
 * 코드 생성 이미지(backend/tools/SampleImageGenerator.java) png.
 */
class SampleImageResourceTest {

    static final List<String> KEYS = List.of("figure", "game", "stand", "shoes", "denim",
            "sunscreen", "cream", "pot", "coffee", "speaker", "tumbler");
    /**
     * 코드 생성 png로 두는 자리 16개. 나머지 17자리는 사진(jpg).
     * game-3·shoes-3: 사진 없음 / figure: 캐릭터 / game-1·2: 게임 화면 타이틀·캐릭터 / pot-2·3: Le Creuset /
     * shoes-1·2: Nike / speaker-3: Marshall / cream-2: Goddessance / sunscreen: Everyday Humans.
     * 사진으로 바꾸면 이 목록에서 빼고, DevCatalogInitializerTest의 jpg·png 장수도 맞춘다.
     */
    static final Set<String> PNG_SLOTS = Set.of("figure-1", "figure-2", "figure-3", "game-1", "game-2", "game-3",
            "pot-2", "pot-3", "shoes-1", "shoes-2", "shoes-3", "speaker-3", "cream-2",
            "sunscreen-1", "sunscreen-2", "sunscreen-3");

    /** 사진(jpg)은 600×600·품질 0.75로 줄여 장당 18~75KB. 여유를 두고 100KB */
    static final long MAX_JPG_BYTES = 100 * 1024;
    /** 코드로 그린 png는 장당 12~21KB */
    static final long MAX_PNG_BYTES = 30 * 1024;

    static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    @Test
    @DisplayName("상품 11개 × 3장 = 33장, 자리마다 {키}-1~3.jpg 또는 .png 하나뿐, 다른 파일 없음")
    void fileNames() throws IOException {
        List<String> names = Arrays.stream(resources()).map(Resource::getFilename).toList();
        List<String> slots = KEYS.stream()
                .flatMap(key -> IntStream.rangeClosed(1, 3).mapToObj(i -> key + "-" + i))
                .toList();

        assertThat(names).hasSize(slots.size());
        assertThat(names).allMatch(name -> name.endsWith(".jpg") || name.endsWith(".png"));
        assertThat(names.stream().map(name -> name.substring(0, name.lastIndexOf('.'))).toList())
                .containsExactlyInAnyOrderElementsOf(slots);
    }

    @Test
    @DisplayName("png는 PNG_SLOTS의 16자리, 나머지 17자리는 jpg")
    void formatPerSlot() throws IOException {
        List<String> names = Arrays.stream(resources()).map(Resource::getFilename).toList();
        assertThat(names.stream().filter(name -> name.endsWith(".png")).map(name -> name.replace(".png", "")).toList())
                .containsExactlyInAnyOrderElementsOf(PNG_SLOTS);
        assertThat(names).filteredOn(name -> name.endsWith(".jpg")).hasSize(33 - PNG_SLOTS.size());
    }

    @Test
    @DisplayName("모두 600×600, 확장자와 실제 형식이 같고 jpg는 100KB·png는 30KB 이하")
    void formatSizeAndBytes() throws IOException {
        for (Resource resource : resources()) {
            String name = resource.getFilename();
            boolean jpg = name.endsWith(".jpg");
            assertThat(resource.contentLength()).as(name)
                    .isPositive().isLessThanOrEqualTo(jpg ? MAX_JPG_BYTES : MAX_PNG_BYTES);
            byte[] signature = jpg ? JPEG_SIGNATURE : PNG_SIGNATURE;
            try (InputStream in = resource.getInputStream()) {
                assertThat(in.readNBytes(signature.length)).as(name).containsExactly(signature);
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
            assertThat(file.getContentType()).as(name).isEqualTo(name.endsWith(".jpg") ? "image/jpeg" : "image/png");
            assertThat(ImageFileValidator.validate(file, name).extension()).as(name)
                    .isEqualTo(name.substring(name.lastIndexOf('.') + 1));
        }
    }

    private static Resource[] resources() throws IOException {
        return new PathMatchingResourcePatternResolver().getResources("classpath:sample-images/*");
    }
}
