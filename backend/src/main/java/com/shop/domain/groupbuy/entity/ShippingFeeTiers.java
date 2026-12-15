package com.shop.domain.groupbuy.entity;

/**
 * 인원 구간별 1인 배송비 (값 객체). 구간 경계는 고정: 10명 미만 / 10~19명 / 20명 이상.
 * 인원이 많은 구간일수록 1인 배송비가 같거나 낮아야 한다 (tier1 ≥ tier2 ≥ tier3, 등록할 때 GroupBuyService가 확인).
 */
public record ShippingFeeTiers(int tier1, int tier2, int tier3) {

    /** 구간2가 시작하는 참여 인원 */
    public static final int TIER2_MIN_PARTICIPANTS = 10;
    /** 구간3이 시작하는 참여 인원 */
    public static final int TIER3_MIN_PARTICIPANTS = 20;

    /** 세 구간이 같은 배송비 (구간 없이 한 가지 배송비) */
    public static ShippingFeeTiers flat(int fee) {
        return new ShippingFeeTiers(fee, fee, fee);
    }

    /** 세 구간 배송비가 모두 같은지 (열 때 고정한 배송비: 자동 오픈·추천값) */
    public boolean isFlat() {
        return tier1 == tier2 && tier2 == tier3;
    }

    /** 0 이상이고 인원이 많은 구간일수록 같거나 낮은지 */
    public boolean isValid() {
        return tier3 >= 0 && tier1 >= tier2 && tier2 >= tier3;
    }

    /** 참여 인원이 participants명일 때 구간의 1인 배송비 */
    public int feeFor(int participants) {
        if (participants >= TIER3_MIN_PARTICIPANTS) {
            return tier3;
        }
        return participants >= TIER2_MIN_PARTICIPANTS ? tier2 : tier1;
    }

    /** participants명에서 다음 구간이 시작하는 인원 (이미 마지막 구간이면 null) */
    public static Integer nextTierMinParticipants(int participants) {
        if (participants < TIER2_MIN_PARTICIPANTS) {
            return TIER2_MIN_PARTICIPANTS;
        }
        return participants < TIER3_MIN_PARTICIPANTS ? TIER3_MIN_PARTICIPANTS : null;
    }
}
