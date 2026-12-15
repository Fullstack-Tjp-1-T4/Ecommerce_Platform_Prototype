package com.shop.domain.member.repository;

import com.shop.domain.member.entity.AuthProvider;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByEmail(String email);

    /** 소셜 회원 찾기 (provider + 소셜 계정 고유 ID) */
    Optional<Member> findByProviderAndProviderId(AuthProvider provider, String providerId);

    boolean existsByEmail(String email);

    boolean existsByNickname(String nickname);

    boolean existsByRole(Role role);

    /**
     * 관리자 회원 검색.
     * keyword가 null이면 전체, 있으면 이메일·닉네임 부분 일치(대소문자 무시).
     * includeDeleted가 false면 탈퇴 회원을 뺀다.
     */
    @Query("""
            select m from Member m
            where (:includeDeleted = true or m.isDeleted = false)
              and (:keyword is null
                   or lower(m.email) like lower(concat('%', :keyword, '%'))
                   or lower(m.nickname) like lower(concat('%', :keyword, '%')))
            """)
    Page<Member> search(@Param("keyword") String keyword,
                        @Param("includeDeleted") boolean includeDeleted,
                        Pageable pageable);
}
