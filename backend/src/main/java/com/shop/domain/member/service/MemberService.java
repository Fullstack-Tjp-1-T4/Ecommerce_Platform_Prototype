package com.shop.domain.member.service;

import com.shop.domain.member.dto.MemberResponse;
import com.shop.domain.member.dto.MemberUpdateRequest;
import com.shop.domain.member.dto.PasswordChangeRequest;
import com.shop.domain.member.dto.WithdrawRequest;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import com.shop.domain.member.exception.MemberErrorCode;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.domain.member.validator.MemberWithdrawalValidator;
import com.shop.global.exception.CustomException;
import com.shop.global.jwt.TokenStore;
import com.shop.global.response.PageResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenStore tokenStore;
    private final AuthService authService;
    /** 다른 도메인이 등록한 탈퇴 전 검사 (지금은 없음 → 빈 리스트) */
    private final List<MemberWithdrawalValidator> withdrawalValidators;

    /**
     * 회원 엔티티 조회 (다른 도메인에서도 사용).
     * 예: {@code Member member = memberService.findMember(memberId);}
     * 없거나 탈퇴한 회원이면 MEMBER_002
     */
    public Member findMember(Long memberId) {
        return memberRepository.findById(memberId)
                .filter(member -> !member.isDeleted())
                .orElseThrow(() -> new CustomException(MemberErrorCode.MEMBER_NOT_FOUND));
    }

    public MemberResponse getMyInfo(Long memberId) {
        return MemberResponse.from(findMember(memberId));
    }

    @Transactional
    public MemberResponse updateMyInfo(Long memberId, MemberUpdateRequest request) {
        Member member = findMember(memberId);
        String nickname = request.nickname();
        if (nickname != null && !nickname.equals(member.getNickname())
                && memberRepository.existsByNickname(nickname)) {
            throw new CustomException(MemberErrorCode.DUPLICATE_NICKNAME);
        }
        member.updateProfile(nickname, request.phone());
        memberRepository.flush(); // updatedAt 반영 후 응답
        return MemberResponse.from(member);
    }

    /**
     * 비밀번호 변경. 소셜 로그인 회원은 MEMBER_006, 현재 비밀번호가 틀리면 MEMBER_004.
     * 바꾼 뒤 Refresh Token을 지워서 다른 기기에서는 다시 로그인하게 한다.
     * (지금 쓰는 Access Token은 만료될 때까지 그대로 쓸 수 있다)
     */
    @Transactional
    public void changePassword(Long memberId, PasswordChangeRequest request) {
        Member member = findMember(memberId);
        if (member.isSocial()) {
            throw new CustomException(MemberErrorCode.SOCIAL_PASSWORD_NOT_SUPPORTED);
        }
        if (!passwordEncoder.matches(request.currentPassword(), member.getPassword())) {
            throw new CustomException(MemberErrorCode.PASSWORD_MISMATCH);
        }
        member.changePassword(passwordEncoder.encode(request.newPassword()));
        tokenStore.deleteRefreshToken(memberId);
    }

    /**
     * 회원 탈퇴 (한 트랜잭션).
     * 1. 비밀번호 확인 (없거나 틀리면 MEMBER_004, 소셜 로그인 회원은 확인하지 않음), 관리자면 MEMBER_005
     * 2. 다른 도메인의 탈퇴 전 검사(MemberWithdrawalValidator)를 모두 호출. 하나라도 예외를 던지면 중단
     * 3. soft delete + 개인정보 비우기 (Member.withdraw)
     * 4. 로그아웃과 같은 방식으로 Refresh Token 삭제 + 지금 Access Token 블랙리스트 등록
     *
     * 토큰 저장소는 DB 트랜잭션에 묶이지 않는다. 그래서 DB 변경을 flush로 먼저 확인한 뒤 마지막에 토큰을 정리한다.
     * (검사나 DB 반영에서 실패하면 토큰은 그대로 남는다)
     */
    @Transactional
    public void withdraw(Long memberId, WithdrawRequest request, String accessToken) {
        Member member = findMember(memberId);
        String password = request == null ? null : request.password();
        if (!member.isSocial()
                && (password == null || password.isBlank() || !passwordEncoder.matches(password, member.getPassword()))) {
            throw new CustomException(MemberErrorCode.PASSWORD_MISMATCH);
        }
        if (member.getRole() == Role.ADMIN) {
            throw new CustomException(MemberErrorCode.ADMIN_CANNOT_WITHDRAW);
        }
        withdrawalValidators.forEach(validator -> validator.validate(memberId));

        member.withdraw();
        memberRepository.flush();

        authService.logout(memberId, accessToken);
    }

    /**
     * 관리자용 회원 목록.
     * @param keyword 이메일·닉네임 부분 일치 (null이나 빈 값이면 전체)
     * @param includeDeleted true면 탈퇴 회원도 포함
     */
    public PageResponse<MemberResponse> getMembers(String keyword, boolean includeDeleted, Pageable pageable) {
        String trimmed = StringUtils.hasText(keyword) ? keyword.trim() : null;
        return PageResponse.from(memberRepository.search(trimmed, includeDeleted, pageable).map(MemberResponse::from));
    }
}
