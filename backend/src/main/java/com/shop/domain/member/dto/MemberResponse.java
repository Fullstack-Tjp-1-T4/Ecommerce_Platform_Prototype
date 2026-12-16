package com.shop.domain.member.dto;

import com.shop.domain.member.entity.AuthProvider;
import com.shop.domain.member.entity.Member;
import com.shop.domain.member.entity.Role;
import java.time.LocalDateTime;

public record MemberResponse(
        Long memberId,
        String email,
        String name,
        String nickname,
        String phone,
        Role role,
        AuthProvider provider,
        boolean deleted,
        LocalDateTime createdAt
) {
    public static MemberResponse from(Member member) {
        return new MemberResponse(
                member.getId(),
                member.getEmail(),
                member.getName(),
                member.getNickname(),
                member.getPhone(),
                member.getRole(),
                member.getProvider(),
                member.isDeleted(),
                member.getCreatedAt()
        );
    }
}
