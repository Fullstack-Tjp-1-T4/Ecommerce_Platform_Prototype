package com.shop.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;

/**
 * 업로드 크기 제한(spring.servlet.multipart.max-file-size 5MB) 초과 → 400 COMMON_001.
 * MockMvc는 크기 제한을 적용하지 않아서 실제 Tomcat을 띄워 확인한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MaxUploadSizeIntegrationTest {

    static final int MB = 1024 * 1024;

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    @DisplayName("파일 하나가 5MB를 넘는 multipart 요청은 컨트롤러 전에 400 COMMON_001 \"이미지는 장당 5MB, 한 번에 10장까지 올릴 수 있어요.\"")
    void overFileSizeLimit() throws Exception {
        // multipart 해석은 컨트롤러를 찾기 전에 일어나므로, 비회원도 호출 가능한 URL로 공통 처리만 확인한다
        HttpResponse<String> response = postFile("/api/auth/login", 5 * MB + 1, null);

        assertThat(response.statusCode()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("success").asBoolean()).isFalse();
        assertThat(body.get("code").asText()).isEqualTo("COMMON_001");
        assertThat(body.get("message").asText()).isEqualTo(GlobalExceptionHandler.UPLOAD_SIZE_EXCEEDED_MESSAGE);
    }

    /** multipart 본문을 직접 만들어 Content-Length를 붙여 보낸다 (chunked 전송이면 Tomcat이 응답 중 연결을 끊을 수 있음) */
    HttpResponse<String> postFile(String path, int size, String accessToken) throws Exception {
        String boundary = "----upload-test-boundary";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"files\"; filename=\"big.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(new byte[size]);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (accessToken != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
