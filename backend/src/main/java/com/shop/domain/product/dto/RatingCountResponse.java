package com.shop.domain.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 평점 분포 한 칸 (상품 상세의 평점 바) */
public record RatingCountResponse(
        @Schema(description = "점수 (5~1)", example = "5")
        int rating,
        @Schema(description = "이 점수의 리뷰 수", example = "7")
        long count,
        @Schema(description = "전체 리뷰 중 비율(%), 반올림. 리뷰가 없으면 0 (합이 99·101일 수 있음)", example = "58")
        int percent
) {
    /** 점수별 개수로 5점부터 1점까지 항상 5칸을 만든다. 없는 점수는 0 */
    public static List<RatingCountResponse> distribution(Map<Integer, Long> countByRating) {
        long total = countByRating.values().stream().mapToLong(Long::longValue).sum();
        List<RatingCountResponse> result = new ArrayList<>(5);
        for (int rating = 5; rating >= 1; rating--) {
            long count = countByRating.getOrDefault(rating, 0L);
            int percent = total == 0 ? 0 : (int) Math.round(count * 100.0 / total);
            result.add(new RatingCountResponse(rating, count, percent));
        }
        return result;
    }
}
