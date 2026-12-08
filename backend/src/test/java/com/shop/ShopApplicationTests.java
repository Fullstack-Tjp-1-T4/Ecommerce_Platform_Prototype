package com.shop;

import static org.assertj.core.api.Assertions.assertThat;

import com.querydsl.jpa.impl.JPAQueryFactory;
import com.shop.domain.member.entity.QMember;
import com.shop.global.jwt.InMemoryTokenStore;
import com.shop.global.jwt.TokenStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ShopApplicationTests {

    @Autowired
    TokenStore tokenStore;

    @Autowired
    JPAQueryFactory queryFactory;

    @Test
    @DisplayName("Redis 없이 memory 모드로 서버(컨텍스트)가 뜬다")
    void contextLoadsWithoutRedis() {
        assertThat(tokenStore).isInstanceOf(InMemoryTokenStore.class);
    }

    @Test
    @DisplayName("QueryDSL Q클래스가 생성되고 JPAQueryFactory로 조회할 수 있다")
    void querydslWorks() {
        QMember member = QMember.member;
        assertThat(queryFactory.selectFrom(member).where(member.email.eq("none@test.com")).fetch()).isEmpty();
    }
}
