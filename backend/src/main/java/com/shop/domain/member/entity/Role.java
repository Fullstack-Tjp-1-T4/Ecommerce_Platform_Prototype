package com.shop.domain.member.entity;

/** 회원 권한. Spring Security에서는 "ROLE_" 접두사를 붙여 사용한다. */
public enum Role {
    USER,
    ADMIN;

    public String getAuthority() {
        return "ROLE_" + name();
    }
}
