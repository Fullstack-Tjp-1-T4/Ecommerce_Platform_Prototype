package com.shop.domain.product.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.product.dto.OriginCountryResponse;
import com.shop.domain.product.repository.OriginCountryCount;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 원산지 합치기 규칙 (DB 없이). MySQL처럼 이미 대소문자를 묶어 오는 경우와 H2처럼 따로 오는 경우 모두 같은 상품 수 */
class OriginCountryMergerTest {

    @Test
    @DisplayName("앞뒤 공백·대소문자만 다르면 합치고, 보여 줄 이름은 상품 수가 가장 많은 표기")
    void mostUsedSpelling() {
        List<OriginCountryResponse> result = OriginCountryMerger.merge(List.of(
                new OriginCountryCount("japan", 1), new OriginCountryCount("Japan", 3),
                new OriginCountryCount(" JAPAN ", 1)));

        assertThat(result).containsExactly(new OriginCountryResponse("Japan", 5));
    }

    @Test
    @DisplayName("공백 때문에 따로 온 같은 표기는 한 표기로 더한 뒤 비교한다 (USA 1 + USA␠ 2 = USA 3 > Usa 2)")
    void spacesOfSameSpellingAddUp() {
        List<OriginCountryResponse> result = OriginCountryMerger.merge(List.of(
                new OriginCountryCount("Usa", 2), new OriginCountryCount("USA", 1), new OriginCountryCount("USA ", 2)));

        assertThat(result).containsExactly(new OriginCountryResponse("USA", 5));
    }

    @Test
    @DisplayName("상품 수가 같으면 가나다순(한국어 Collator)으로 앞선 표기, 입력 순서와 상관없음")
    void tieBreakByKoreanOrder() {
        OriginCountryResponse expected = OriginCountryMerger.merge(List.of(
                new OriginCountryCount("Mexico", 1), new OriginCountryCount("mexico", 1))).get(0);
        OriginCountryResponse reversed = OriginCountryMerger.merge(List.of(
                new OriginCountryCount("mexico", 1), new OriginCountryCount("Mexico", 1))).get(0);

        assertThat(expected).isEqualTo(new OriginCountryResponse("mexico", 2)).isEqualTo(reversed);
    }

    @Test
    @DisplayName("null·빈 값·공백뿐인 값은 빼고, 가운데 띄어쓰기가 다르면 따로, 이름은 가나다순 (Collator는 띄어쓰기를 거의 무시해 전세계가 전 세계보다 앞)")
    void blankSkippedInnerSpacesKept() {
        List<OriginCountryResponse> result = OriginCountryMerger.merge(List.of(
                new OriginCountryCount(null, 4), new OriginCountryCount("", 1), new OriginCountryCount("  ", 2),
                new OriginCountryCount("일본", 1), new OriginCountryCount("전 세계", 1),
                new OriginCountryCount("전세계", 1), new OriginCountryCount("brazil", 1)));

        assertThat(result).extracting(OriginCountryResponse::name)
                .containsExactly("brazil", "일본", "전세계", "전 세계");
    }

    @Test
    @DisplayName("빈 입력은 빈 목록")
    void empty() {
        assertThat(OriginCountryMerger.merge(List.of())).isEmpty();
    }
}
