package com.shop.domain.member.repository;

import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByNickname(String nickname);

    boolean existsByRole(Role role);
}
