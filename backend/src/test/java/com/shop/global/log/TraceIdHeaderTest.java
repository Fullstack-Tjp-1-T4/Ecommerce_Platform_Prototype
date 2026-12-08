package com.shop.global.log;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.member.entity.Role;
import com.shop.global.jwt.JwtProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 모든 응답(정상·에러)에 X-Trace-Id가 있고, 로그의 traceId와 같은 값이다 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class TraceIdHeaderTest {

    private static final String HEADER = MdcTraceIdFilter.TRACE_ID_HEADER;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtProvider jwtProvider;

    @Test
    @DisplayName("정상 응답: 헤더의 traceId가 [REQ]·[RES] 로그의 traceId와 같다")
    void sameAsLog(CapturedOutput output) throws Exception {
        String traceId = mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(header().string(HEADER, org.hamcrest.Matchers.matchesPattern("[0-9a-f]{8}")))
                .andReturn().getResponse().getHeader(HEADER);

        assertThat(output.getOut())
                .contains("[" + traceId + "]")
                .containsPattern("\\[" + traceId + "\\].*\\[REQ\\] GET /api/products")
                .containsPattern("\\[" + traceId + "\\].*\\[RES\\] GET /api/products -> 200");
    }

    @Test
    @DisplayName("에러 응답(401 필터 단계, 403, 404)에도 헤더가 있고, 요청마다 값이 다르다")
    void errorResponses() throws Exception {
        String unauthorized = mockMvc.perform(get("/api/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HEADER))
                .andReturn().getResponse().getHeader(HEADER);

        String userToken = jwtProvider.createAccessToken(1L, Role.USER);
        String forbidden = mockMvc.perform(get("/api/admin/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(header().exists(HEADER))
                .andReturn().getResponse().getHeader(HEADER);

        String notFound = mockMvc.perform(get("/api/no-such-url")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isNotFound())
                .andExpect(header().exists(HEADER))
                .andReturn().getResponse().getHeader(HEADER);

        assertThat(new String[] {unauthorized, forbidden, notFound}).doesNotHaveDuplicates();
    }
}
