package com.shop.support;

import com.shop.domain.member.loginattempt.InMemoryLoginAttemptStore;
import com.shop.global.jwt.InMemoryTokenStore;
import org.springframework.context.ApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.support.AbstractTestExecutionListener;

/**
 * 모든 스프링 테스트(@SpringBootTest 등)에서 테스트 메서드가 끝날 때마다 메모리 저장소를 비운다.
 * - InMemoryTokenStore: Refresh Token, 로그아웃 블랙리스트
 * - InMemoryLoginAttemptStore: 로그인 실패 횟수
 * 테스트끼리 같은 스프링 컨텍스트(같은 빈)를 다시 쓰기 때문에, 비우지 않으면 앞 테스트의 기록이 다음 테스트에 남는다.
 *
 * 등록: src/test/resources/META-INF/spring.factories (테스트 클래스마다 따로 붙일 필요 없음)
 */
public class InMemoryStoreCleanupListener extends AbstractTestExecutionListener {

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void afterTestMethod(TestContext testContext) {
        if (!testContext.hasApplicationContext()) {
            return;
        }
        ApplicationContext context = testContext.getApplicationContext();
        context.getBeanProvider(InMemoryTokenStore.class).ifAvailable(InMemoryTokenStore::clear);
        context.getBeanProvider(InMemoryLoginAttemptStore.class).ifAvailable(InMemoryLoginAttemptStore::clear);
    }
}
