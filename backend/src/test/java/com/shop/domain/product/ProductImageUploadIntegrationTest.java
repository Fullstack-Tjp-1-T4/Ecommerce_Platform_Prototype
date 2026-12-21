package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.repository.ProductRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.util.FileSystemUtils;

/**
 * 관리자 상품 이미지 업로드 (POST /api/admin/products/{productId}/images) 통합 테스트.
 * 대부분은 MockMvc로, 업로드 크기 제한(Tomcat에서만 적용)은 실제 HTTP 요청으로 확인한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + ProductImageUploadIntegrationTest.UPLOAD_DIR)
class ProductImageUploadIntegrationTest {

    /** 테스트용 업로드 폴더 (backend/build 아래라 커밋되지 않는다) */
    static final String UPLOAD_DIR = "build/test-uploads";

    private static final String PASSWORD = "password123";
    private static final int MB = 1024 * 1024;
    private static final String UUID_NAME = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @LocalServerPort
    int port;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductImageRepository productImageRepository;

    Category category;
    Product product;
    String adminToken;
    String userToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        memberRepository.save(Member.createAdmin("admin@test.com", passwordEncoder.encode(PASSWORD), "관리자"));
        memberRepository.save(Member.createUser("user@test.com", passwordEncoder.encode(PASSWORD),
                "홍길동", "구매자", "010-1234-5678"));
        adminToken = login("admin@test.com");
        userToken = login("user@test.com");
        category = categoryRepository.save(Category.create("피규어"));
        product = productRepository.save(Product.create(category, "한정판 로봇 피규어", "설명", null, ItemCondition.NEW));
    }

    @AfterEach
    void tearDown() throws IOException {
        cleanUp();
    }

    @Test
    @DisplayName("1. jpg·png 2장 → 201, 순서 1·2, UUID 파일명으로 저장, 상품 상세 images에 나오고 비어 있던 썸네일은 첫 이미지")
    void upload() throws Exception {
        byte[] jpg = jpg(100);
        byte[] png = png(200);

        JsonNode data = data(upload(adminToken, product.getId(),
                file("photo 1.jpg", "image/jpeg", jpg), file("photo2.PNG", "image/png", png))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true)));

        assertThat(data).hasSize(2);
        assertThat(data.get(0).get("sortOrder").asInt()).isEqualTo(1);
        assertThat(data.get(1).get("sortOrder").asInt()).isEqualTo(2);
        String jpgUrl = data.get(0).get("imageUrl").asText();
        String pngUrl = data.get(1).get("imageUrl").asText();
        assertThat(jpgUrl).matches("/uploads/products/" + product.getId() + "/" + UUID_NAME + "\\.jpg");
        assertThat(pngUrl).matches("/uploads/products/" + product.getId() + "/" + UUID_NAME + "\\.png");
        assertThat(Files.readAllBytes(storedPath(jpgUrl))).isEqualTo(jpg);
        assertThat(Files.readAllBytes(storedPath(pngUrl))).isEqualTo(png);

        mockMvc.perform(get("/api/products/{id}", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thumbnailUrl").value(jpgUrl))
                .andExpect(jsonPath("$.data.images.length()").value(2))
                .andExpect(jsonPath("$.data.images[0].imageId").value(data.get(0).get("imageId").asLong()))
                .andExpect(jsonPath("$.data.images[0].imageUrl").value(jpgUrl))
                .andExpect(jsonPath("$.data.images[1].imageUrl").value(pngUrl));
    }

    @Test
    @DisplayName("2. 한 번 더 올리면(webp) 순서 3부터 이어지고 기존 썸네일은 그대로. 썸네일이 있던 상품도 그대로")
    void appendKeepsThumbnail() throws Exception {
        JsonNode first = data(upload(adminToken, product.getId(), file("a.jpg", "image/jpeg", jpg(10)),
                file("b.png", "image/png", png(10))).andExpect(status().isCreated()));
        String thumbnail = first.get(0).get("imageUrl").asText();

        JsonNode second = data(upload(adminToken, product.getId(), file("c.webp", "image/webp", webp(10)))
                .andExpect(status().isCreated()));

        assertThat(second.get(0).get("sortOrder").asInt()).isEqualTo(3);
        assertThat(second.get(0).get("imageUrl").asText()).endsWith(".webp");
        assertThat(productRepository.findById(product.getId()).orElseThrow().getThumbnailUrl()).isEqualTo(thumbnail);

        Product withThumbnail = productRepository.save(Product.create(category, "텀블러", null,
                "https://placehold.co/600x600?text=Tumbler", ItemCondition.NEW));
        upload(adminToken, withThumbnail.getId(), file("d.jpg", "image/jpeg", jpg(10)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].sortOrder").value(1));
        assertThat(productRepository.findById(withThumbnail.getId()).orElseThrow().getThumbnailUrl())
                .isEqualTo("https://placehold.co/600x600?text=Tumbler");
    }

    @Test
    @DisplayName("3. 저장된 이미지 URL은 토큰 없이 GET하면 200과 같은 내용")
    void publicGet() throws Exception {
        byte[] png = png(300);
        String url = data(upload(adminToken, product.getId(), file("a.png", "image/png", png))
                .andExpect(status().isCreated())).get(0).get("imageUrl").asText();

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().bytes(png));
    }

    static Stream<Arguments> unsupportedFiles() {
        return Stream.of(
                Arguments.of("gif (확장자·Content-Type·내용 모두 gif)",
                        file("a.gif", "image/gif", "GIF89a-------".getBytes(StandardCharsets.US_ASCII))),
                Arguments.of("내용이 텍스트인 .jpg",
                        file("a.jpg", "image/jpeg", "hello, not an image".getBytes(StandardCharsets.UTF_8))),
                Arguments.of("png 내용에 .jpg 이름·image/jpeg (시그니처 불일치)", file("a.jpg", "image/jpeg", png(10))),
                Arguments.of("jpg 내용·이름에 Content-Type image/png (Content-Type 불일치)",
                        file("a.jpg", "image/png", jpg(10))),
                Arguments.of("jpg 내용에 Content-Type application/octet-stream",
                        file("a.jpg", "application/octet-stream", jpg(10))),
                Arguments.of("jpg 내용·Content-Type에 확장자 없음", file("photo", "image/jpeg", jpg(10))),
                Arguments.of("jpg 내용·Content-Type에 .exe 확장자", file("a.exe", "image/jpeg", jpg(10))),
                Arguments.of("RIFF지만 WEBP가 아닌 .webp (wav)",
                        file("a.webp", "image/webp", "RIFF0000WAVEfmt ".getBytes(StandardCharsets.US_ASCII))),
                Arguments.of("jpg 시그니처보다 짧은 파일", file("a.jpg", "image/jpeg", new byte[] {(byte) 0xFF})));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unsupportedFiles")
    @DisplayName("4. 확장자·Content-Type·시그니처 중 하나라도 안 맞으면 400 PRODUCT_002, 파일·DB 모두 저장 안 됨")
    void unsupported(String description, MockMultipartFile file) throws Exception {
        upload(adminToken, product.getId(), file)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_002"))
                .andExpect(jsonPath("$.message").value("files[0]: 지원하지 않는 이미지 형식입니다."));
        assertNothingSaved();
    }

    @Test
    @DisplayName("5. 5MB 넘는 파일이 서비스까지 오면 400 PRODUCT_003 (Spring 제한 뒤의 안전장치)")
    void tooLargeInService() throws Exception {
        // MockMvc는 Spring 업로드 제한을 적용하지 않아서 서비스 검사까지 온다
        upload(adminToken, product.getId(), file("big.jpg", "image/jpeg", jpg(5 * MB + 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_003"));
        assertNothingSaved();
    }

    @Test
    @DisplayName("6. 정상 1장 + 잘못된 1장이면 400이고 정상 파일도 저장 안 됨 (전부 검사한 뒤 저장)")
    void allOrNothing() throws Exception {
        upload(adminToken, product.getId(), file("ok.jpg", "image/jpeg", jpg(10)),
                file("bad.gif", "image/gif", "GIF89a".getBytes(StandardCharsets.US_ASCII)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRODUCT_002"))
                .andExpect(jsonPath("$.message").value("files[1]: 지원하지 않는 이미지 형식입니다."));
        assertNothingSaved();
    }

    @Test
    @DisplayName("7. 파일 없음·11장·빈 파일(0바이트)은 400 COMMON_001")
    void invalidCount() throws Exception {
        upload(adminToken, product.getId())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("files: 이미지 파일을 1개 이상 올려 주세요."));

        MockMultipartFile[] eleven = new MockMultipartFile[11];
        Arrays.setAll(eleven, i -> file(i + ".jpg", "image/jpeg", jpg(10)));
        upload(adminToken, product.getId(), eleven)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("files: 이미지는 한 번에 10개까지 올릴 수 있습니다."));

        upload(adminToken, product.getId(), file("empty.jpg", "image/jpeg", new byte[0]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"))
                .andExpect(jsonPath("$.message").value("files[0]: 빈 파일입니다."));

        mockMvc.perform(post("/api/admin/products/{id}/images", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
        assertNothingSaved();
    }

    @Test
    @DisplayName("8. 일반 회원 403 AUTH_004, 로그인 안 함 401 AUTH_005, 없는 상품 404 PRODUCT_001 (모두 저장 안 됨)")
    void accessAndNotFound() throws Exception {
        upload(userToken, product.getId(), file("a.jpg", "image/jpeg", jpg(10)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));
        upload(null, product.getId(), file("a.jpg", "image/jpeg", jpg(10)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
        upload(adminToken, 999_999L, file("a.jpg", "image/jpeg", jpg(10)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_001"));
        assertNothingSaved();
        assertThat(Files.exists(Path.of(UPLOAD_DIR, "products", "999999"))).isFalse();
    }

    @Test
    @DisplayName("9. 원래 파일명에 ../ 가 있어도 products/{id}/UUID.jpg로만 저장되고 업로드 폴더 밖에는 아무것도 안 생긴다")
    void traversalFilename() throws Exception {
        Path escaped = Path.of(UPLOAD_DIR).toAbsolutePath().getParent().resolve("evil.jpg");

        String url = data(upload(adminToken, product.getId(), file("../../evil.jpg", "image/jpeg", jpg(10)))
                .andExpect(status().isCreated())).get(0).get("imageUrl").asText();

        assertThat(url).matches("/uploads/products/" + product.getId() + "/" + UUID_NAME + "\\.jpg");
        assertThat(Files.exists(escaped)).isFalse();
        assertThat(storedFiles()).containsExactly(storedPath(url));
    }

    @Test
    @DisplayName("10. 실제 HTTP: 4MB는 201 (Spring 기본 1MB 제한 해제), 5MB 초과는 컨트롤러 전에 400 COMMON_001")
    void springUploadLimit() throws Exception {
        HttpResponse<String> ok = httpUpload(adminToken, "four.jpg", jpg(4 * MB));
        assertThat(ok.statusCode()).isEqualTo(201);
        assertThat(objectMapper.readTree(ok.body()).at("/data/0/sortOrder").asInt()).isEqualTo(1);

        HttpResponse<String> tooLarge = httpUpload(adminToken, "big.jpg", jpg(5 * MB + 1));
        assertThat(tooLarge.statusCode()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(tooLarge.body());
        assertThat(body.get("code").asText()).isEqualTo("COMMON_001");
        assertThat(body.get("message").asText()).isEqualTo("이미지는 장당 5MB, 한 번에 10장까지 올릴 수 있어요.");
        assertThat(productImageRepository.count()).isEqualTo(1);
        assertThat(storedFiles()).hasSize(1);
    }

    @Test
    @DisplayName("11. 실제 HTTP: 장당 딱 5MB 이미지 10장을 한 번에 올리면 201 (요청 제한 55MB 안)")
    void maxFilesAtMaxSize() throws Exception {
        HttpResponse<String> response = httpUpload(adminToken, "five.jpg", jpg(5 * MB), 10);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(objectMapper.readTree(response.body()).get("data")).hasSize(10);
        assertThat(productImageRepository.count()).isEqualTo(10);
    }

    // ---- 이미지 바이트 (시그니처 + 채움) ----

    static byte[] jpg(int size) {
        return withHeader(size, (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0);
    }

    static byte[] png(int size) {
        return withHeader(size, (byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G', (byte) '\r', (byte) '\n', (byte) 0x1A,
                (byte) '\n');
    }

    static byte[] webp(int size) {
        byte[] header = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII);
        return withHeader(size, header);
    }

    private static byte[] withHeader(int size, byte... header) {
        byte[] bytes = new byte[Math.max(size, header.length)];
        System.arraycopy(header, 0, bytes, 0, header.length);
        for (int i = header.length; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    static MockMultipartFile file(String filename, String contentType, byte[] bytes) {
        return new MockMultipartFile("files", filename, contentType, bytes);
    }

    // ---- 요청 ----

    private ResultActions upload(String token, Long productId, MockMultipartFile... files) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/admin/products/{id}/images", productId);
        for (MockMultipartFile file : files) {
            request.file(file);
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    /** 실제 Tomcat으로 보낸다. Content-Length를 붙여 보낸다 (chunked면 크기 초과 응답 중 연결이 끊길 수 있음) */
    private HttpResponse<String> httpUpload(String token, String filename, byte[] bytes) throws Exception {
        return httpUpload(token, filename, bytes, 1);
    }

    /**
     * 같은 파일을 count장 담아 보낸다.
     * 본문을 한 배열로 모으지 않고 조각(구분자·파일 바이트)을 이어 붙여 차례로 흘려보낸다.
     * 예전처럼 ByteArrayOutputStream에 5MB × 10장(약 50MB)을 모으면 배열을 늘릴 때마다 복사하고 toByteArray()로 한 번 더 복사해
     * 테스트 JVM 기본 최대 힙(512MB)에서 OutOfMemoryError가 났다. 이제 파일 바이트 배열 하나를 count번 다시 쓰므로 추가 메모리가 거의 없다.
     * 조각마다 길이를 알기 때문에 concat 전체 길이도 정해져 Content-Length가 그대로 붙는다 (chunked 아님).
     */
    private HttpResponse<String> httpUpload(String token, String filename, byte[] bytes, int count) throws Exception {
        String boundary = "----image-upload-test";
        String partHeader = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"" + filename
                + "\"\r\nContent-Type: image/jpeg\r\n\r\n";
        List<HttpRequest.BodyPublisher> parts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            parts.add(HttpRequest.BodyPublishers.ofString(partHeader, StandardCharsets.UTF_8));
            parts.add(HttpRequest.BodyPublishers.ofByteArray(bytes));
            parts.add(HttpRequest.BodyPublishers.ofString("\r\n", StandardCharsets.UTF_8));
        }
        parts.add(HttpRequest.BodyPublishers.ofString("--" + boundary + "--\r\n", StandardCharsets.UTF_8));
        HttpRequest.BodyPublisher body = HttpRequest.BodyPublishers.concat(parts.toArray(HttpRequest.BodyPublisher[]::new));
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/admin/products/" + product.getId() + "/images"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + boundary)
                .POST(body)
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).get("data");
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).at("/data/accessToken").asText();
    }

    // ---- 확인·정리 ----

    private static Path storedPath(String url) {
        return Path.of(UPLOAD_DIR, url.substring("/uploads/".length()));
    }

    private static List<Path> storedFiles() throws IOException {
        Path products = Path.of(UPLOAD_DIR, "products");
        if (!Files.exists(products)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(products)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    private void assertNothingSaved() throws IOException {
        assertThat(productImageRepository.count()).isZero();
        assertThat(storedFiles()).isEmpty();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getThumbnailUrl()).isNull();
    }

    private void cleanUp() throws IOException {
        FileSystemUtils.deleteRecursively(Path.of(UPLOAD_DIR, "products"));
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        jdbcTemplate.update("delete from group_buy");
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }
}
