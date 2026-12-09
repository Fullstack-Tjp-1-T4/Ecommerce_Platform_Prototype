package com.shop.global.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

/** 로컬 파일 저장: UUID 파일명, 업로드 폴더 밖으로 나가는 경로 차단 */
class LocalFileStorageServiceTest {

    private static final byte[] CONTENT = {1, 2, 3, 4};

    @TempDir
    Path tempDir;

    Path root;
    Path outsideFile;
    LocalFileStorageService storage;

    @BeforeEach
    void setUp() throws IOException {
        root = tempDir.resolve("uploads");
        outsideFile = Files.writeString(tempDir.resolve("secret.txt"), "secret");
        storage = new LocalFileStorageService(new FileStorageProperties(root.toString()));
    }

    @Test
    @DisplayName("1. {directory}/{UUID}.{확장자}로 저장하고 /uploads/... URL을 돌려준다. 원래 파일명은 쓰지 않는다")
    void store() throws IOException {
        MockMultipartFile file = new MockMultipartFile("files", "../../원래 이름.jpg", "image/jpeg", CONTENT);

        String url = storage.store(file, "products/12", "jpg");

        assertThat(url).matches("/uploads/products/12/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg");
        Path saved = root.resolve(url.substring("/uploads/".length()));
        assertThat(Files.readAllBytes(saved)).isEqualTo(CONTENT);
        assertThat(onlyFilesUnder(tempDir)).containsExactlyInAnyOrder(saved, outsideFile);
    }

    @Test
    @DisplayName("2. 같은 파일을 두 번 저장해도 이름이 겹치지 않는다")
    void uniqueNames() {
        MockMultipartFile file = new MockMultipartFile("files", "a.png", "image/png", CONTENT);

        assertThat(storage.store(file, "products/1", "png")).isNotEqualTo(storage.store(file, "products/1", "png"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"..", "../x", "products/../..", "products/../../x", "/abs", "/", "products/",
            "products//1", "./products", "products\\1", "C:/x", "Products", "제품", " products"})
    @DisplayName("3. directory가 형식에 맞지 않으면(../, 절대 경로, 빈 값 등) 거부하고 아무것도 저장하지 않는다")
    void invalidDirectory(String directory) throws IOException {
        MockMultipartFile file = new MockMultipartFile("files", "a.jpg", "image/jpeg", CONTENT);

        assertThatThrownBy(() -> storage.store(file, directory, "jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(root)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"../jpg", "j/pg", ".jpg", "jpg/..", "JPG", "abcdefghijk"})
    @DisplayName("4. 확장자가 형식에 맞지 않으면 거부한다")
    void invalidExtension(String extension) {
        MockMultipartFile file = new MockMultipartFile("files", "a.jpg", "image/jpeg", CONTENT);

        assertThatThrownBy(() -> storage.store(file, "products/1", extension))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(root)).isFalse();
    }

    @Test
    @DisplayName("5. delete: 저장한 파일을 지운다. 없는 파일·외부 URL은 아무것도 하지 않는다")
    void delete() {
        String url = storage.store(new MockMultipartFile("files", "a.jpg", "image/jpeg", CONTENT), "products/1", "jpg");
        Path saved = root.resolve(url.substring("/uploads/".length()));

        storage.delete(url);
        storage.delete(url);
        storage.delete("https://placehold.co/600x600?text=Figure");
        storage.delete(null);

        assertThat(Files.exists(saved)).isFalse();
        assertThat(Files.exists(outsideFile)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/uploads/../secret.txt", "/uploads/products/../../secret.txt", "/uploads/",
            "/uploads/..", "/uploads/products\\..\\..\\secret.txt"})
    @DisplayName("6. delete: 업로드 폴더 밖(또는 폴더 자체)을 가리키면 거부하고 지우지 않는다")
    void deleteOutsideRoot(String url) {
        assertThatThrownBy(() -> storage.delete(url)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Files.exists(outsideFile)).isTrue();
    }

    @Test
    @DisplayName("7. 업로드 폴더 설정이 비어 있으면 실행 폴더가 아니라 기본값 ./uploads를 쓴다")
    void blankUploadDir() {
        assertThat(new FileStorageProperties("  ").uploadRoot())
                .isEqualTo(Path.of("uploads").toAbsolutePath().normalize());
        assertThat(new FileStorageProperties(null).uploadRoot())
                .isEqualTo(Path.of("uploads").toAbsolutePath().normalize());
    }

    private static List<Path> onlyFilesUnder(Path dir) throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }
}
