package com.shop.global.response;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * 페이지 응답 형식. page는 0부터 시작한다.
 * 사용 예: {@code PageResponse.from(memberPage.map(MemberResponse::from))}
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext
) {
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext()
        );
    }
}
