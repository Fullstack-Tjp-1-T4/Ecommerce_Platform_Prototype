package com.shop.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.repository.MemberRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/**
 * 운영처럼 Caddy(같은 서버) 뒤에서 X-Forwarded-For로 실제 IP를 쓰는지 (server.forward-headers-strategy=native).
 * MockMvc는 Tomcat을 거치지 않아 실제 서버(RANDOM_PORT)에 HTTP로 보낸다. 테스트 클라이언트는 127.0.0.1이라 Caddy와 같은 위치.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.forward-headers-strategy=native",
        "app.login-attempt.max-failures=5", "app.login-attempt.lock-duration=10m",
        "app.find-account.max-requests=10", "app.find-account.window=10m"})
@ActiveProfiles("test")
class ForwardedHeadersIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final String ATTACKER_IP = "203.0.113.66";
    private static final String OWNER_IP = "198.51.100.7";

    @LocalServerPort
    int port;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    ObjectMapper objectMapper;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
        memberRepository.save(Member.createUser("a@test.com", passwordEncoder.encode(PASSWORD), "홍길동", "닉네임A", null));
    }

    @Test
    @DisplayName("prod 설정: 127.0.0.1에서만 듣고, forward-headers-strategy=native")
    void prodConfig() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-prod.yml"));
        Properties prod = yaml.getObject();
        assertThat(prod.getProperty("server.address")).isEqualTo("${SERVER_ADDRESS:127.0.0.1}");
        assertThat(prod.getProperty("server.forward-headers-strategy")).isEqualTo("${SERVER_FORWARD_HEADERS_STRATEGY:native}");
    }

    @Test
    @DisplayName("로그인 잠금이 실제 IP 기준: 공격자 IP가 5번 틀려 막혀도, 다른 IP의 본인은 로그인된다")
    void loginLockoutUsesForwardedIp() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(post("/api/auth/login", Map.of("email", "a@test.com", "password", "wrong-pass1"), ATTACKER_IP)
                    .statusCode()).isEqualTo(401);
        }
        HttpResponse<String> locked = post("/api/auth/login", Map.of("email", "a@test.com", "password", PASSWORD), ATTACKER_IP);
        assertThat(locked.statusCode()).isEqualTo(429);
        assertThat(locked.body()).contains("AUTH_006");

        HttpResponse<String> owner = post("/api/auth/login", Map.of("email", "a@test.com", "password", PASSWORD), OWNER_IP);
        assertThat(owner.statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("계정 찾기 횟수도 실제 IP 기준: 한 IP가 10번 써도 다른 IP는 된다")
    void findAccountLimitUsesForwardedIp() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(post("/api/auth/find-account", Map.of("email", "a@test.com"), "203.0.113.77").statusCode())
                    .isEqualTo(200);
        }
        HttpResponse<String> limited = post("/api/auth/find-account", Map.of("email", "a@test.com"), "203.0.113.77");
        assertThat(limited.statusCode()).isEqualTo(429);
        assertThat(limited.body()).contains("AUTH_013");
        assertThat(post("/api/auth/find-account", Map.of("email", "a@test.com"), "198.51.100.77").statusCode())
                .isEqualTo(200);
    }

    private HttpResponse<String> post(String path, Map<String, String> body, String forwardedFor)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
