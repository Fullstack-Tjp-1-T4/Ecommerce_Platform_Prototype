package com.shop.domain.groupbuy.policy;

import com.shop.domain.groupbuy.entity.ShippingFeeTiers;
import com.shop.domain.product.entity.MediaFormat;
import com.shop.domain.product.entity.MediaInfo;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * 공동구매 가격·배송비 표와 기본값 (자동 오픈·관리자 추천값에서 쓴다). 값을 바꿀 때는 이 파일만 고친다.
 * <p>
 * 가격: 형식별 기본가 + (장수 - 1) x 1장당 가산. 박스세트면 장수 가산 없이 기본가 x 2.5.
 * 한정판·컬러면 그다음 x 1.1, 마지막에 100원 단위 반올림.
 * <p>
 * 배송비: #41 인원 구간 방식으로 저장한다. 구간 경계는 #41 그대로(구간1 = 10명 미만, 구간2 = 10~19명, 구간3 = 20명 이상)이고,
 * 값은 표를 한 칸 당겨 쓴다: 구간1 = 10명 총액 ÷ 10, 구간2 = 10명 총액 ÷ 10, 구간3 = 20명 총액 ÷ 20 (예: LP 12,000 / 12,000 / 9,000).
 * 그래서 마감 인원이 n명(10명 이상)이면 거두는 배송비 n x 확정 배송비가 n명 이상인 가장 가까운 표 인원(10·20·30)의 총액보다
 * 적지 않다 (구간 경계 바로 위 인원에서 총액보다 덜 거두는 일이 없게 한 팀 결정).
 * 참여할 때는 그때 인원 구간의 배송비를 내고, 목표 달성 마감 때 최종 인원 구간으로 확정 배송비가 정해져
 * 더 낸 참여자는 차액을 환불받는다 (ShippingFeeTiers·GroupBuy·결제 쪽 기존 #41 동작 그대로).
 * 목표 인원·한정 수량은 고른 구간(10·20·30)으로 정한다. 관리자가 구간별 배송비를 직접 입력하는 등록도 그대로 쓸 수 있다.
 */
public final class GroupBuyPricingPolicy {

    /** 고를 수 있는 구간 (= 목표 인원) */
    public static final List<Integer> TIERS = List.of(10, 20, 30);
    /** 자동 오픈 구간 */
    public static final int DEFAULT_TIER = 10;
    /** 한정 수량 = 목표 인원 x 3 */
    public static final int MAX_COUNT_PER_TARGET = 3;
    /** 1인당 최대 구매 수량 (= 한정 수량 ÷ 목표 인원이라 매진이면 항상 목표 달성) */
    public static final int MAX_PER_MEMBER = 3;
    /** 모집 기간 */
    public static final Duration DURATION = Duration.ofDays(14);

    static final BigDecimal LIMITED_RATE = new BigDecimal("1.1");
    static final BigDecimal BOX_SET_RATE = new BigDecimal("2.5");

    /** 형식별 표 (원) */
    private enum Rate {
        //            형식                기본가   1장당 가산  개별 배송비  10명 총액  20명 총액  30명 총액
        VINYL(MediaFormat.VINYL,       42_400, 15_000, 25_000, 120_000, 180_000, 210_000),
        CD(MediaFormat.CD,             29_900, 8_000, 15_000, 60_000, 90_000, 105_000),
        CASSETTE(MediaFormat.CASSETTE, 19_000, 6_000, 12_000, 50_000, 70_000, 90_000),
        OTHER(MediaFormat.OTHER,       30_000, 0, 20_000, 100_000, 150_000, 180_000);

        final MediaFormat format;
        final int basePrice;
        final int perExtraDisc;
        final int soloShippingFee;
        final int[] totalShippingFees; // TIERS 순서

        Rate(MediaFormat format, int basePrice, int perExtraDisc, int soloShippingFee, int... totalShippingFees) {
            this.format = format;
            this.basePrice = basePrice;
            this.perExtraDisc = perExtraDisc;
            this.soloShippingFee = soloShippingFee;
            this.totalShippingFees = totalShippingFees;
        }

        static Rate of(MediaFormat format) {
            MediaFormat f = format == null ? MediaFormat.OTHER : format;
            return Arrays.stream(values()).filter(r -> r.format == f).findFirst().orElse(OTHER);
        }
    }

    private GroupBuyPricingPolicy() {
    }

    /** 구간 값이 10·20·30 중 하나인지 */
    public static boolean isValidTier(int tier) {
        return TIERS.contains(tier);
    }

    /** 공동구매 가격 (100원 단위 반올림) */
    public static int itemPrice(MediaInfo info) {
        MediaInfo media = info == null ? MediaInfo.UNKNOWN : info;
        Rate rate = Rate.of(media.format());
        BigDecimal price = media.boxSet()
                ? BigDecimal.valueOf(rate.basePrice).multiply(BOX_SET_RATE)
                : BigDecimal.valueOf(rate.basePrice + (long) (media.quantity() - 1) * rate.perExtraDisc);
        if (media.limited()) {
            price = price.multiply(LIMITED_RATE);
        }
        return price.setScale(-2, RoundingMode.HALF_UP).intValueExact();
    }

    /** 혼자 살 때 배송비 (형식별 기본 배송비) */
    public static int soloShippingFee(MediaFormat format) {
        return Rate.of(format).soloShippingFee;
    }

    /** 구간의 공동 배송 총액. 구간이 10·20·30이 아니면 IllegalArgumentException */
    public static int totalShippingFee(MediaFormat format, int tier) {
        return Rate.of(format).totalShippingFees[tierIndex(tier)];
    }

    /** 구간 총액 ÷ 그 구간 인원 (표의 값은 모두 나누어떨어진다) */
    public static int perPersonShippingFee(MediaFormat format, int tier) {
        return totalShippingFee(format, tier) / tier;
    }

    /**
     * 형식의 인원 구간별 1인 배송비 (#41 방식으로 저장할 값, 표를 한 칸 당겨 씀).
     * 구간1(10명 미만) = 10명 총액 ÷ 10, 구간2(10~19명) = 10명 총액 ÷ 10, 구간3(20명 이상) = 20명 총액 ÷ 20
     */
    public static ShippingFeeTiers shippingFeeTiers(MediaFormat format) {
        int tenFee = perPersonShippingFee(format, TIERS.get(0));
        return new ShippingFeeTiers(tenFee, tenFee, perPersonShippingFee(format, TIERS.get(1)));
    }

    /** 구간을 골랐을 때 공동구매 조건 전체. 인원 구간별 배송비는 고른 구간과 상관없이 표의 세 값 */
    public static Terms terms(MediaInfo info, int tier) {
        MediaInfo media = info == null ? MediaInfo.UNKNOWN : info;
        return new Terms(itemPrice(media), soloShippingFee(media.format()), totalShippingFee(media.format(), tier),
                shippingFeeTiers(media.format()), tier, tier * MAX_COUNT_PER_TARGET, MAX_PER_MEMBER);
    }

    private static int tierIndex(int tier) {
        int index = TIERS.indexOf(tier);
        if (index < 0) {
            throw new IllegalArgumentException("구간은 " + TIERS + " 중 하나여야 합니다: " + tier);
        }
        return index;
    }

    /**
     * 공동구매 조건.
     *
     * @param itemPrice            공동구매 가격
     * @param soloShippingFee      개별 배송비
     * @param totalShippingFee     고른 구간의 공동 배송 총액 (안내용)
     * @param shippingFeeTiers     인원 구간별 1인 배송비 (#41 방식)
     * @param targetCount          목표 인원 (= 구간)
     * @param maxCount             한정 수량 (= 목표 x 3)
     * @param maxPerMember         1인당 최대 구매 수량
     */
    public record Terms(int itemPrice, int soloShippingFee, int totalShippingFee, ShippingFeeTiers shippingFeeTiers,
                        int targetCount, int maxCount, int maxPerMember) {
    }
}
