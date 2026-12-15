package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.groupbuy.policy.GroupBuyPricingPolicy;
import com.shop.domain.product.entity.MediaFormat;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.entity.ReleaseFormat;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 외부 형식 목록 → 가격 계산용 형식 정보 */
class MediaInfoTest {

    @Test
    @DisplayName("형식이 하나면 그 형식·장수 그대로 (2LP)")
    void single() {
        MediaInfo info = MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 2, List.of("LP", "Album"), null)));

        assertThat(info).isEqualTo(new MediaInfo(MediaFormat.VINYL, 2, false, false));
        assertThat(GroupBuyPricingPolicy.itemPrice(info)).isEqualTo(57_400);
    }

    @Test
    @DisplayName("형식이 섞이면 첫 형식 기준. 장수는 첫 형식과 이름이 같은 항목만 더한다")
    void mixedUsesFirst() {
        MediaInfo info = MediaInfo.of(List.of(
                new ReleaseFormat("CD", 1, List.of("Album"), null),
                new ReleaseFormat("Vinyl", 2, List.of("LP"), null),
                new ReleaseFormat("cd", 1, List.of(), null)));

        assertThat(info.format()).isEqualTo(MediaFormat.CD);
        assertThat(info.quantity()).isEqualTo(2);
    }

    @Test
    @DisplayName("Limited Edition 설명이 있으면 한정 (어느 항목이든)")
    void limitedEdition() {
        assertThat(MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 1, List.of("LP", "Limited Edition"), null)))
                .limited()).isTrue();
        assertThat(MediaInfo.of(List.of(new ReleaseFormat("Box Set", 1, List.of("limited edition"), null),
                new ReleaseFormat("CD", 3, List.of(), null))).limited()).isTrue();
        assertThat(MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 1, List.of("LP", "Numbered"), null)))
                .limited()).isFalse();
    }

    @Test
    @DisplayName("컬러: 자유 입력칸(text)에 색 단어가 있거나 설명에 Colored가 있으면. 검정·White Label·180g은 아니다")
    void colored() {
        for (String text : List.of("Red Marbled", "Clear", "Coloured", "Transparent Blue", "Splatter", "Gold",
                "Translucent Green, 180g", "white")) {
            assertThat(MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 1, List.of("LP"), text))).limited())
                    .as(text).isTrue();
        }
        for (String text : List.of("Black", "180g", "Gatefold", "White Label", "Remastered", "Credit Card")) {
            assertThat(MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 1, List.of("LP"), text))).limited())
                    .as(text).isFalse();
        }
        assertThat(MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 1, List.of("Colored"), null))).limited()).isTrue();
    }

    @Test
    @DisplayName("Box Set 항목이 있으면 박스세트. 기준 형식은 Box Set 다음 첫 형식 (LP 4장 박스 한정 = 116,600원)")
    void boxSet() {
        MediaInfo info = MediaInfo.of(List.of(
                new ReleaseFormat("Box Set", 1, List.of("Limited Edition"), null),
                new ReleaseFormat("Vinyl", 4, List.of("LP"), null)));

        assertThat(info).isEqualTo(new MediaInfo(MediaFormat.VINYL, 4, true, true));
        assertThat(GroupBuyPricingPolicy.itemPrice(info)).isEqualTo(116_600);
    }

    @Test
    @DisplayName("비었거나 null이면 UNKNOWN(그 외 1장), Box Set만 있으면 그 외 형식 박스. 장수는 1~99")
    void edgeCases() {
        assertThat(MediaInfo.of(null)).isEqualTo(MediaInfo.UNKNOWN);
        assertThat(MediaInfo.of(List.of())).isEqualTo(MediaInfo.UNKNOWN);
        assertThat(MediaInfo.of(List.of(new ReleaseFormat("Box Set", 1, null, null))))
                .isEqualTo(new MediaInfo(MediaFormat.OTHER, 1, false, true));
        assertThat(MediaInfo.of(List.of(new ReleaseFormat("Vinyl", 500, List.of(), null))).quantity()).isEqualTo(99);
        assertThat(new ReleaseFormat("Vinyl", 0, null, null).quantity()).isEqualTo(1);
    }
}
