package com.shop.domain.member.service;

import com.shop.domain.member.dto.MemberPatterns;
import com.shop.domain.member.entity.Member;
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
 * 로컬 시연용 회원 자동 생성 (dev 프로필에서만. prod·test에서는 만들지 않는다).
 * user1~3@test.com 중 없는 회원만 만든다. 비밀번호는 DEV_USER_PASSWORD(backend/.env), 없으면 아무것도 만들지 않는다.
 *
 * 실행: .\gradlew.bat bootRun --args="--spring.profiles.active=dev"
 * 비밀번호 값은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@Profile("dev & !prod & !test")
@RequiredArgsConstructor
public class DevUserInitializer implements ApplicationRunner {

    static final int USER_COUNT = 3;

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.dev-users.password:}")
    private String password;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(password)) {
            log.info("[DevUserInitializer] DEV_USER_PASSWORD가 없어 시연용 회원 생성을 건너뜁니다.");
            return;
        }
        if (!password.matches(MemberPatterns.PASSWORD)) {
            log.warn("[DevUserInitializer] DEV_USER_PASSWORD가 회원 비밀번호 규칙(영문·숫자 포함 8~20자)에 맞지 않아 건너뜁니다.");
            return;
        }
        String encoded = passwordEncoder.encode(password);
        for (int i = 1; i <= USER_COUNT; i++) {
            createIfAbsent("user" + i + "@test.com", "테스트회원" + i, encoded);
        }
    }

    private void createIfAbsent(String email, String nickname, String encodedPassword) {
        if (memberRepository.existsByEmail(email)) {
            return;
        }
        if (memberRepository.existsByNickname(nickname)) {
            log.warn("[DevUserInitializer] 닉네임 {}이(가) 이미 있어 {}을(를) 만들지 않습니다.", nickname, LogMasking.email(email));
            return;
        }
        memberRepository.save(Member.createUser(email, encodedPassword, "테스트회원", nickname, null));
        log.info("[DevUserInitializer] 시연용 회원을 만들었습니다: {}", LogMasking.email(email));
    }
}
