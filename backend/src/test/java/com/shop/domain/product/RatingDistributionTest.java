package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.product.dto.RatingCountResponse;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 평점 분포 5칸 만들기 (RatingCountResponse.distribution) */
class RatingDistributionTest {

    @Test
    @DisplayName("리뷰 5·5·4·1 → 5점 2개 50%, 4점 1개 25%, 3·2점 0, 1점 1개 25%")
    void distribution() {
        assertThat(RatingCountResponse.distribution(Map.of(5, 2L, 4, 1L, 1, 1L))).containsExactly(
                new RatingCountResponse(5, 2, 50),
                new RatingCountResponse(4, 1, 25),
                new RatingCountResponse(3, 0, 0),
                new RatingCountResponse(2, 0, 0),
                new RatingCountResponse(1, 1, 25));
    }

    @Test
    @DisplayName("리뷰가 없으면 5칸 모두 0, 비율은 반올림 (1/3 → 33)")
    void emptyAndRounding() {
        assertThat(RatingCountResponse.distribution(Map.of()))
                .extracting(RatingCountResponse::rating, RatingCountResponse::count, RatingCountResponse::percent)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(5, 0L, 0), org.assertj.core.groups.Tuple.tuple(4, 0L, 0),
                        org.assertj.core.groups.Tuple.tuple(3, 0L, 0), org.assertj.core.groups.Tuple.tuple(2, 0L, 0),
                        org.assertj.core.groups.Tuple.tuple(1, 0L, 0));
        assertThat(RatingCountResponse.distribution(Map.of(5, 1L, 4, 1L, 3, 1L)))
                .extracting(RatingCountResponse::percent).containsExactly(33, 33, 33, 0, 0);
        // 2/3 → 67 (반올림)
        assertThat(RatingCountResponse.distribution(Map.of(5, 2L, 1, 1L)))
                .extracting(RatingCountResponse::percent).containsExactly(67, 0, 0, 0, 33);
    }
}
