package com.shop.global.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.FileSystemUtils;

/** GET /uploads/**: 비회원도 업로드 파일을 열 수 있고, GET 외 메서드는 공개되지 않으며, 업로드 폴더 밖은 열리지 않는다 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + UploadsPublicAccessTest.UPLOAD_DIR)
class UploadsPublicAccessTest {

    /** 테스트용 업로드 폴더 (backend/build 아래라 커밋되지 않는다) */
    static final String UPLOAD_DIR = "build/test-uploads";

    private static final byte[] IMAGE = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};
    private static final String SECRET = "do-not-serve";

    @Autowired
    MockMvc mockMvc;

    Path publicDir;
    Path secretFile;

    @BeforeEach
    void setUp() throws IOException {
        publicDir = Files.createDirectories(Path.of(UPLOAD_DIR, "public-access-test"));
        Files.write(publicDir.resolve("a.png"), IMAGE);
        // 업로드 폴더 바로 바깥 파일 (../로 열리면 안 됨)
        secretFile = Files.writeString(Path.of(UPLOAD_DIR).toAbsolutePath().getParent()
                .resolve("public-access-test-secret.txt"), SECRET);
    }

    @AfterEach
    void tearDown() throws IOException {
        FileSystemUtils.deleteRecursively(publicDir);
        Files.deleteIfExists(secretFile);
    }

    @Test
    @DisplayName("1. 토큰 없이 GET하면 200과 파일 내용")
    void getWithoutToken() throws Exception {
        mockMvc.perform(get("/uploads/public-access-test/a.png"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(IMAGE));
    }

    @Test
    @DisplayName("2. 없는 파일은 404 COMMON_003")
    void notFound() throws Exception {
        mockMvc.perform(get("/uploads/public-access-test/none.png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMMON_003"));
    }

    @Test
    @DisplayName("3. GET 외 메서드(POST·PUT·DELETE)는 공개가 아니라 토큰 없으면 401 AUTH_005")
    void otherMethodsNeedLogin() throws Exception {
        for (HttpMethod method : new HttpMethod[] {HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE}) {
            mockMvc.perform(request(method, "/uploads/public-access-test/a.png"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH_005"));
        }
        assertThat(Files.readAllBytes(publicDir.resolve("a.png"))).isEqualTo(IMAGE);
    }

    @Test
    @DisplayName("4. ../ 로 업로드 폴더 밖 파일을 요청해도 열리지 않는다 (요청 거부 또는 200 아님)")
    void traversalBlocked() throws Exception {
        for (String path : new String[] {
                "/uploads/../public-access-test-secret.txt",
                "/uploads/%2e%2e/public-access-test-secret.txt",
                "/uploads/public-access-test/..%2f..%2fpublic-access-test-secret.txt"}) {
            MvcResult result;
            try {
                result = mockMvc.perform(get(path)).andReturn();
            } catch (Exception rejected) {
                continue; // Spring Security 방화벽(StrictHttpFirewall)이 요청 자체를 거부
            }
            assertThat(result.getResponse().getStatus()).as(path).isNotEqualTo(200);
            assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).as(path).doesNotContain(SECRET);
        }
    }
}
