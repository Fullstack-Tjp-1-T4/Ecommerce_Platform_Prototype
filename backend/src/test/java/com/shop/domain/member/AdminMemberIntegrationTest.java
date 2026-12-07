package com.shop.domain.member;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.jwt.JwtProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 관리자 회원 목록 GET /api/admin/members (H2 + 메모리 토큰 저장소) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminMemberIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MemberRepository memberRepository;

    @Autowired
    JwtProvider jwtProvider;

    String adminToken;
    String userToken;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAllInBatch();
        Member admin = memberRepository.save(Member.createAdmin("admin@test.com", "ENCODED", "관리자"));
        Member user = memberRepository.save(Member.createUser("alice@test.com", "ENCODED", "앨리스", "앨리스", null));
        memberRepository.save(Member.createUser("bob@test.com", "ENCODED", "밥", "Bobby", null));
        Member withdrawn = memberRepository.save(
                Member.createUser("carol@test.com", "ENCODED", "캐럴", "캐럴", null));
        withdrawn.withdraw(); // deleted_{id}@withdrawn.local, 탈퇴회원_{id}
        memberRepository.save(withdrawn);

        adminToken = jwtProvider.createAccessToken(admin.getId(), Role.ADMIN);
        userToken = jwtProvider.createAccessToken(user.getId(), Role.USER);
    }

    @Test
    @DisplayName("ADMIN 200: 최신 가입순, 비밀번호 없음, 탈퇴 회원은 기본으로 빠짐")
    void adminOk() throws Exception {
        list(get("/api/admin/members"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[*].email",
                        contains("bob@test.com", "alice@test.com", "admin@test.com")))
                .andExpect(jsonPath("$.data.content[0].password").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].memberId").isNumber())
                .andExpect(jsonPath("$.data.content[0].createdAt").exists())
                .andExpect(jsonPath("$.data.content[*].deleted", not(hasItem(true))));
    }

    @Test
    @DisplayName("includeDeleted=true면 탈퇴 회원도 deleted=true로 포함")
    void includeDeleted() throws Exception {
        list(get("/api/admin/members").param("includeDeleted", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.content[0].deleted").value(true))
                .andExpect(jsonPath("$.data.content[0].nickname").value(org.hamcrest.Matchers.startsWith("탈퇴회원_")));
    }

    @Test
    @DisplayName("keyword: 이메일·닉네임 부분 일치, 대소문자 무시")
    void search() throws Exception {
        list(get("/api/admin/members").param("keyword", "ALICE"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].email").value("alice@test.com"));

        list(get("/api/admin/members").param("keyword", "bob"))   // 닉네임 Bobby, 이메일 bob@
                .andExpect(jsonPath("$.data.totalElements").value(1));

        list(get("/api/admin/members").param("keyword", "test.com"))
                .andExpect(jsonPath("$.data.totalElements").value(3));

        // 탈퇴 회원의 원래 이메일로는 찾을 수 없다 (비식별화됨)
        list(get("/api/admin/members").param("keyword", "carol").param("includeDeleted", "true"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("page·size: 페이지 나누기, size는 최대 50으로 줄임, 음수 page는 400")
    void paging() throws Exception {
        list(get("/api/admin/members").param("page", "1").param("size", "2"))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.hasNext").value(false));

        list(get("/api/admin/members").param("size", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.size").value(50));

        list(get("/api/admin/members").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_001"));
    }

    @Test
    @DisplayName("USER는 403 AUTH_004, 토큰 없으면 401 AUTH_005")
    void forbidden() throws Exception {
        mockMvc.perform(get("/api/admin/members").header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH_004"));

        mockMvc.perform(get("/api/admin/members"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_005"));
    }

    private ResultActions list(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken));
    }
}
