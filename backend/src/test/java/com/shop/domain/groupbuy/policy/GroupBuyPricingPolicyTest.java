package com.shop.domain.groupbuy.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.groupbuy.policy.GroupBuyPricingPolicy.Terms;
import com.shop.domain.product.entity.MediaFormat;
import com.shop.domain.product.entity.MediaInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GroupBuyPricingPolicyTest {

    @ParameterizedTest(name = "{0} 1장 = {1}원")
    @CsvSource({"VINYL, 42400", "CD, 29900", "CASSETTE, 19000", "OTHER, 30000"})
    @DisplayName("형식별 기본가 (1장, 한정·박스 아님)")
    void basePrice(MediaFormat format, int expected) {
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(format, 1, false, false))).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} {1}장 = {2}원")
    @CsvSource({"VINYL, 2, 57400", "VINYL, 3, 72400", "CD, 2, 37900", "CD, 3, 45900",
            "CASSETTE, 2, 25000", "OTHER, 3, 30000"})
    @DisplayName("여러 장이면 1장당 LP +15,000 / CD +8,000 / 카세트 +6,000 (그 외는 가산 없음)")
    void extraDiscs(MediaFormat format, int quantity, int expected) {
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(format, quantity, false, false)))
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("한정판·컬러면 +10% 후 100원 반올림: 2LP 한정 (42,400+15,000) x 1.1 = 63,140 → 63,100")
    void limited() {
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.VINYL, 1, true, false)))
                .isEqualTo(46_600); // 46,640
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.VINYL, 2, true, false)))
                .isEqualTo(63_100);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CD, 1, true, false)))
                .isEqualTo(32_900); // 32,890
    }

    @Test
    @DisplayName("박스세트는 장수 가산 없이 기본가 x 2.5, 한정이면 그다음 x 1.1")
    void boxSet() {
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.VINYL, 4, false, true)))
                .isEqualTo(106_000);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.VINYL, 4, true, true)))
                .isEqualTo(116_600);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CD, 5, false, true)))
                .isEqualTo(74_800); // 74,750 → 반올림
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CASSETTE, 3, true, true)))
                .isEqualTo(52_300); // 47,500 x 1.1 = 52,250 → 반올림
    }

    @Test
    @DisplayName("100원 반올림 경계: 50원 이상은 올리고 50원 미만은 내린다")
    void roundingBoundary() {
        // CD 박스 = 74,750 (50 → 올림), 카세트 1장 한정 = 20,900 (딱 맞음), LP 1장 한정 = 46,640 (40 → 내림)
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CD, 1, false, true))).isEqualTo(74_800);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CASSETTE, 1, true, false)))
                .isEqualTo(20_900);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.VINYL, 1, true, false)))
                .isEqualTo(46_600);
        // CD 3장 한정 = 45,900 x 1.1 = 50,490 → 50,500 / CD 2장 한정 = 37,900 x 1.1 = 41,690 → 41,700
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CD, 3, true, false))).isEqualTo(50_500);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(MediaFormat.CD, 2, true, false))).isEqualTo(41_700);
    }

    @Test
    @DisplayName("형식 정보가 없으면(null·UNKNOWN) 그 외 형식 1장 = 30,000원")
    void unknown() {
        assertThat(GroupBuyPricingPolicy.itemPrice(null)).isEqualTo(30_000);
        assertThat(GroupBuyPricingPolicy.itemPrice(MediaInfo.UNKNOWN)).isEqualTo(30_000);
        assertThat(GroupBuyPricingPolicy.itemPrice(new MediaInfo(null, 0, false, false))).isEqualTo(30_000);
    }

    @ParameterizedTest(name = "{0}: 개별 {1}원, 10명 {2}({3}) / 20명 {4}({5}) / 30명 {6}({7})")
    @CsvSource({
            "VINYL, 25000, 120000, 12000, 180000, 9000, 210000, 7000",
            "CD, 15000, 60000, 6000, 90000, 4500, 105000, 3500",
            "CASSETTE, 12000, 50000, 5000, 70000, 3500, 90000, 3000",
            "OTHER, 20000, 100000, 10000, 150000, 7500, 180000, 6000"})
    @DisplayName("형식별 개별 배송비와 구간별 공동 배송 총액·1인 배송비")
    void shippingTable(MediaFormat format, int solo, int total10, int per10, int total20, int per20,
                       int total30, int per30) {
        assertThat(GroupBuyPricingPolicy.soloShippingFee(format)).isEqualTo(solo);
        assertThat(GroupBuyPricingPolicy.totalShippingFee(format, 10)).isEqualTo(total10);
        assertThat(GroupBuyPricingPolicy.perPersonShippingFee(format, 10)).isEqualTo(per10);
        assertThat(GroupBuyPricingPolicy.totalShippingFee(format, 20)).isEqualTo(total20);
        assertThat(GroupBuyPricingPolicy.perPersonShippingFee(format, 20)).isEqualTo(per20);
        assertThat(GroupBuyPricingPolicy.totalShippingFee(format, 30)).isEqualTo(total30);
        assertThat(GroupBuyPricingPolicy.perPersonShippingFee(format, 30)).isEqualTo(per30);
    }

    @Test
    @DisplayName("모든 형식·구간에서 1인 배송비 x 목표 인원 = 총액 (나머지 없음), 1인 배송비 < 개별 배송비")
    void perPersonDividesExactly() {
        for (MediaFormat format : MediaFormat.values()) {
            for (int tier : GroupBuyPricingPolicy.TIERS) {
                int per = GroupBuyPricingPolicy.perPersonShippingFee(format, tier);
                assertThat(per * tier).isEqualTo(GroupBuyPricingPolicy.totalShippingFee(format, tier));
                assertThat(per).isLessThan(GroupBuyPricingPolicy.soloShippingFee(format));
            }
        }
    }

    @Test
    @DisplayName("구간 조건: 목표 = 구간, 한정 = 목표 x 3, 1인 최대 3개는 floor(한정 ÷ 목표) 이하 (GROUP_BUY_006에 안 걸림)")
    void terms() {
        for (int tier : GroupBuyPricingPolicy.TIERS) {
            Terms terms = GroupBuyPricingPolicy.terms(new MediaInfo(MediaFormat.VINYL, 2, true, false), tier);
            assertThat(terms.targetCount()).isEqualTo(tier);
            assertThat(terms.maxCount()).isEqualTo(tier * 3);
            assertThat(terms.maxPerMember()).isEqualTo(3)
                    .isLessThanOrEqualTo(GroupBuy.maxAllowedPerMember(terms.maxCount(), terms.targetCount()));
            assertThat(terms.itemPrice()).isEqualTo(63_100);
            assertThat(terms.soloShippingFee()).isEqualTo(25_000);
        }
        Terms twenty = GroupBuyPricingPolicy.terms(new MediaInfo(MediaFormat.CD, 1, false, false), 20);
        assertThat(twenty.totalShippingFee()).isEqualTo(90_000);
        // 인원 구간별 배송비는 고른 구간과 상관없이 표의 세 값 (#41 방식)
        assertThat(twenty.shippingFeeTiers()).isEqualTo(new ShippingFeeTiers(6_000, 6_000, 4_500));
    }

    @ParameterizedTest(name = "{0}: {1} / {2} / {3}")
    @CsvSource({"VINYL, 12000, 12000, 9000", "CD, 6000, 6000, 4500", "CASSETTE, 5000, 5000, 3500",
            "OTHER, 10000, 10000, 7500"})
    @DisplayName("#41 구간 세 값(표 한 칸 당김): 구간1 = 10명 총액÷10, 구간2 = 10명 총액÷10, 구간3 = 20명 총액÷20 (순서 검증 통과)")
    void shippingFeeTiers(MediaFormat format, int tier1, int tier2, int tier3) {
        ShippingFeeTiers tiers = GroupBuyPricingPolicy.shippingFeeTiers(format);

        assertThat(tiers).isEqualTo(new ShippingFeeTiers(tier1, tier2, tier3));
        assertThat(tiers.isValid()).isTrue();
        assertThat(tiers.isFlat()).isFalse();
    }

    @ParameterizedTest(name = "{0} {1}명 마감: 거두는 배송비 ≥ {2}명 총액")
    @CsvSource({
            "VINYL, 10, 10", "VINYL, 19, 20", "VINYL, 20, 20", "VINYL, 30, 30",
            "CD, 10, 10", "CD, 19, 20", "CD, 20, 20", "CD, 30, 30",
            "CASSETTE, 10, 10", "CASSETTE, 19, 20", "CASSETTE, 20, 20", "CASSETTE, 30, 30",
            "OTHER, 10, 10", "OTHER, 19, 20", "OTHER, 20, 20", "OTHER, 30, 30"})
    @DisplayName("손해 없음: 마감 인원 n명이면 차액 환불 뒤 거두는 배송비(n x 확정 배송비) ≥ n명 이상인 가장 가까운 표 인원의 총액")
    void noShippingLoss(MediaFormat format, int participants, int tableCount) {
        int finalFee = GroupBuyPricingPolicy.shippingFeeTiers(format).feeFor(participants);

        assertThat((long) participants * finalFee)
                .isGreaterThanOrEqualTo(GroupBuyPricingPolicy.totalShippingFee(format, tableCount));
    }

    @Test
    @DisplayName("손해 없음(참고): 10~30명 모든 마감 인원에서 거두는 배송비 ≥ 표 총액을 이은 직선 값 (표에 없는 인원은 앞뒤 총액 사이로 추정)")
    void noShippingLossForEveryCount() {
        for (MediaFormat format : MediaFormat.values()) {
            ShippingFeeTiers tiers = GroupBuyPricingPolicy.shippingFeeTiers(format);
            for (int n = 10; n <= 30; n++) {
                int low = n < 20 ? 10 : 20;
                int high = low + 10;
                long lowTotal = GroupBuyPricingPolicy.totalShippingFee(format, low);
                long highTotal = GroupBuyPricingPolicy.totalShippingFee(format, high);
                long estimated = lowTotal + (highTotal - lowTotal) * (n - low) / 10;
                assertThat((long) n * tiers.feeFor(n)).as("%s %d명", format, n).isGreaterThanOrEqualTo(estimated);
            }
        }
    }

    @Test
    @DisplayName("구간은 10·20·30만. 그 외는 IllegalArgumentException")
    void invalidTier() {
        assertThat(GroupBuyPricingPolicy.isValidTier(10)).isTrue();
        assertThat(GroupBuyPricingPolicy.isValidTier(15)).isFalse();
        assertThatThrownBy(() -> GroupBuyPricingPolicy.totalShippingFee(MediaFormat.VINYL, 15))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GroupBuyPricingPolicy.terms(MediaInfo.UNKNOWN, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("외부 형식 이름 → 형식 (대소문자 무시, 모르는 이름·null은 그 외)")
    void mediaFormatFromExternalName() {
        assertThat(MediaFormat.fromExternalName("Vinyl")).isEqualTo(MediaFormat.VINYL);
        assertThat(MediaFormat.fromExternalName("cd")).isEqualTo(MediaFormat.CD);
        assertThat(MediaFormat.fromExternalName(" Cassette ")).isEqualTo(MediaFormat.CASSETTE);
        assertThat(MediaFormat.fromExternalName("DVD")).isEqualTo(MediaFormat.OTHER);
        assertThat(MediaFormat.fromExternalName(null)).isEqualTo(MediaFormat.OTHER);
    }
}
