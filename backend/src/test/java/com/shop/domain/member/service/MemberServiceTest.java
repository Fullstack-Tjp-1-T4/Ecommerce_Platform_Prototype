package com.shop.domain.member.service;

import static com.shop.domain.member.service.AuthServiceTest.assertErrorCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shop.domain.member.dto.MemberResponse;
import com.shop.domain.member.dto.MemberUpdateRequest;
import com.shop.domain.member.dto.PasswordChangeRequest;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.jwt.TokenStore;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** MemberService 단위 테스트 (DB·Spring 없이 Mockito로만) */
@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    @Mock
    MemberRepository memberRepository;

    @Mock
    PasswordEncoder passwordEncoder;

    @Mock
    TokenStore tokenStore;

    @InjectMocks
    MemberService memberService;

    @Test
    @DisplayName("findMember: 없는 회원이면 MEMBER_002")
    void findMemberNotFound() {
        given(memberRepository.findById(1L)).willReturn(Optional.empty());

        assertErrorCode(() -> memberService.findMember(1L), MemberErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    @DisplayName("findMember: 탈퇴 회원이면 MEMBER_002")
    void findMemberWithdrawn() {
        Member member = member();
        member.withdraw();
        given(memberRepository.findById(1L)).willReturn(Optional.of(member));

        assertErrorCode(() -> memberService.findMember(1L), MemberErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    @DisplayName("내 정보 수정: 다른 회원이 쓰는 닉네임이면 MEMBER_003")
    void updateDuplicateNickname() {
        given(memberRepository.findById(1L)).willReturn(Optional.of(member()));
        given(memberRepository.existsByNickname("닉네임B")).willReturn(true);

        assertErrorCode(() -> memberService.updateMyInfo(1L, new MemberUpdateRequest("닉네임B", null)),
                MemberErrorCode.DUPLICATE_NICKNAME);
    }

    @Test
    @DisplayName("내 정보 수정: 내 닉네임 그대로면 중복 검사를 하지 않고, null 값은 바꾸지 않는다")
    void updateKeepsNullFields() {
        given(memberRepository.findById(1L)).willReturn(Optional.of(member()));

        MemberResponse response = memberService.updateMyInfo(1L, new MemberUpdateRequest("닉네임A", null));

        verify(memberRepository, never()).existsByNickname(anyString());
        assertThat(response.nickname()).isEqualTo("닉네임A");
        assertThat(response.phone()).isEqualTo("010-1234-5678");
    }

    @Test
    @DisplayName("비밀번호 변경: 현재 비밀번호가 틀리면 MEMBER_004, 아무것도 바꾸지 않는다")
    void changePasswordMismatch() {
        Member member = member();
        given(memberRepository.findById(1L)).willReturn(Optional.of(member));
        given(passwordEncoder.matches("wrong", "ENCODED")).willReturn(false);

        assertErrorCode(
                () -> memberService.changePassword(1L, new PasswordChangeRequest("wrong", "newPassword123")),
                MemberErrorCode.PASSWORD_MISMATCH);
        assertThat(member.getPassword()).isEqualTo("ENCODED");
        verify(tokenStore, never()).deleteRefreshToken(anyLong());
    }

    @Test
    @DisplayName("비밀번호 변경: 성공하면 암호화한 새 비밀번호로 바꾸고 Refresh Token을 지운다")
    void changePasswordSuccess() {
        Member member = member();
        given(memberRepository.findById(1L)).willReturn(Optional.of(member));
        given(passwordEncoder.matches("password123", "ENCODED")).willReturn(true);
        given(passwordEncoder.encode("newPassword123")).willReturn("NEW_ENCODED");

        memberService.changePassword(1L, new PasswordChangeRequest("password123", "newPassword123"));

        assertThat(member.getPassword()).isEqualTo("NEW_ENCODED");
        verify(tokenStore).deleteRefreshToken(1L);
    }

    private static Member member() {
        Member member = Member.createUser("a@test.com", "ENCODED", "홍길동", "닉네임A", "010-1234-5678");
        ReflectionTestUtils.setField(member, "id", 1L);
        return member;
    }
}
