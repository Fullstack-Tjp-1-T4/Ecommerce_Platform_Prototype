package com.shop.domain.member.entity;

import com.shop.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 회원 엔티티 (테이블: member).
 * setter 없이 정적 팩토리(createUser)로 만들고, 값 변경은 의미 있는 메서드(updateProfile, changePassword, withdraw)로만 한다.
 */
@Getter
@Entity
@Table(name = "member")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    /** BCrypt 해시만 저장한다. 원문 비밀번호를 넣지 말 것. */
    @Column(nullable = false)
    private String password;

    @Column(nullable = false, length = 30)
    private String name;

    /** 화면(리뷰 작성자, 마이페이지)에 표시되는 이름 */
    @Column(nullable = false, unique = true, length = 20)
    private String nickname;

    @Column(length = 20)
    private String phone;

    /** MySQL에서 ENUM 타입이 아니라 VARCHAR(10)으로 만들기 위해 JdbcTypeCode 지정 */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private Role role;

    /** 탈퇴 여부 */
    @Column(name = "is_deleted", nullable = false)
    private boolean isDeleted;

    private Member(String email, String encodedPassword, String name, String nickname, String phone, Role role) {
        this.email = email;
        this.password = encodedPassword;
        this.name = name;
        this.nickname = nickname;
        this.phone = phone;
        this.role = role;
        this.isDeleted = false;
    }

    /** 일반 회원 생성 (비밀번호는 반드시 암호화한 값을 넘긴다) */
    public static Member createUser(String email, String encodedPassword, String name, String nickname, String phone) {
        return new Member(email, encodedPassword, name, nickname, phone, Role.USER);
    }

    /** 관리자 생성 (AdminInitializer에서만 사용) */
    public static Member createAdmin(String email, String encodedPassword, String nickname) {
        return new Member(email, encodedPassword, "관리자", nickname, null, Role.ADMIN);
    }

    /** 내 정보 수정. null로 넘긴 값은 바꾸지 않는다. */
    public void updateProfile(String nickname, String phone) {
        if (nickname != null) {
            this.nickname = nickname;
        }
        if (phone != null) {
            this.phone = phone;
        }
    }

    /** 비밀번호 변경 (암호화한 값을 넘긴다) */
    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    /** 탈퇴 회원의 이메일 도메인 (실제로 메일이 가지 않는 주소) */
    public static final String WITHDRAWN_EMAIL_DOMAIN = "@withdrawn.local";

    /** 탈퇴 회원 닉네임·이름 앞부분 */
    public static final String WITHDRAWN_NAME = "탈퇴회원";

    /**
     * 회원 탈퇴 (soft delete).
     * 행은 지우지 않는다. 주문·리뷰가 member_id로 이 행을 참조하기 때문이다.
     * 대신 개인정보를 비워서, 같은 이메일·닉네임으로 다시 가입할 수 있게 한다.
     * (email·nickname은 UNIQUE라서 memberId를 붙여 겹치지 않게 만든다)
     */
    public void withdraw() {
        this.isDeleted = true;
        this.email = "deleted_" + id + WITHDRAWN_EMAIL_DOMAIN;
        this.nickname = WITHDRAWN_NAME + "_" + id;
        this.name = WITHDRAWN_NAME;
        this.phone = null;
    }
}
