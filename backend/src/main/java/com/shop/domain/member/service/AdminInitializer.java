package com.shop.domain.member.service;

import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import com.shop.domain.member.repository.MemberRepository;
import com.shop.global.log.LogMasking;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 서버 시작 시 관리자 계정 자동 생성.
 * .env의 ADMIN_EMAIL, ADMIN_PASSWORD가 모두 있고 ADMIN 계정이 하나도 없을 때만 만든다.
 * 테스트 프로필에서는 실행하지 않는다.
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.email:}")
    private String adminEmail;

    @Value("${app.admin.password:}")
    private String adminPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(adminEmail) || !StringUtils.hasText(adminPassword)) {
            log.info("[AdminInitializer] ADMIN_EMAIL/ADMIN_PASSWORD가 없어 관리자 생성을 건너뜁니다.");
            return;
        }
        if (memberRepository.existsByRole(Role.ADMIN)) {
            return;
        }
        if (memberRepository.existsByEmail(adminEmail)) {
            log.warn("[AdminInitializer] {} 는 이미 일반 회원으로 가입되어 있어 관리자를 만들지 않습니다.", LogMasking.email(adminEmail));
            return;
        }
        memberRepository.save(Member.createAdmin(adminEmail, passwordEncoder.encode(adminPassword), "관리자"));
        log.info("[AdminInitializer] 관리자 계정을 만들었습니다: {}", LogMasking.email(adminEmail));
    }
}
