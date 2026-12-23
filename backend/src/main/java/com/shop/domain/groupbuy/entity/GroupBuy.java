package com.shop.domain.groupbuy.entity;

import com.shop.domain.product.entity.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 공동구매 (테이블: group_buy).
 * 목표 인원이 모이면 해외 배송비(total_shipping_fee)를 목표 인원으로 나눠 낸다.
 * 금액은 모두 원 단위. updated_at이 없는 테이블이라 BaseTimeEntity 대신 created_at만 직접 기록한다.
 */
@Getter
@Entity
@Table(name = "group_buy")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GroupBuy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "group_buy_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "origin_country", nullable = false, length = 50)
    private String originCountry;

    /** 상품 1개 가격 */
    @Column(name = "item_price", nullable = false)
    private int itemPrice;

    /** 해외 배송비 총액 (안내용. 1인 배송비 계산에는 아래 인원 구간별 배송비를 쓴다) */
    @Column(name = "total_shipping_fee", nullable = false)
    private int totalShippingFee;

    /** 혼자 살 때 배송비 (절약 금액 표시용) */
    @Column(name = "solo_shipping_fee", nullable = false)
    private int soloShippingFee;

    /**
     * 인원 구간별 1인 배송비 (관리자가 등록할 때 정하고, 등록 후에는 바꿀 수 없다).
     * 구간1: 참여 인원 10명 미만, 구간2: 10~19명, 구간3: 20명 이상. 구간1 ≥ 구간2 ≥ 구간3
     */
    @Column(name = "shipping_fee_tier1", nullable = false, updatable = false)
    private int shippingFeeTier1;

    @Column(name = "shipping_fee_tier2", nullable = false, updatable = false)
    private int shippingFeeTier2;

    @Column(name = "shipping_fee_tier3", nullable = false, updatable = false)
    private int shippingFeeTier3;

    /**
     * 확정 1인 배송비. 목표 달성(SUCCESS)으로 마감할 때 최종 참여 인원의 구간으로 정하고 이후 바뀌지 않는다.
     * 그 전(모집 중)이나 실패(FAILED)면 null. 이보다 더 낸 참여자는 스케줄러가 차액만 부분 환불한다.
     */
    @Column(name = "final_shipping_fee")
    private Integer finalShippingFee;

    /** 목표 인원 */
    @Column(name = "target_count", nullable = false)
    private int targetCount;

    /**
     * 현재 참여 인원 (회원 기준: 한 회원이 여러 번 주문해도 1명).
     * 결제 승인 때 늘고 마감 전 참여 취소 때 줄어든다. (백엔드C GroupBuyStockRepository의 조건부 UPDATE)
     */
    @Column(name = "participant_count", nullable = false)
    private int participantCount;

    /** 한정 수량 */
    @Column(name = "max_count", nullable = false)
    private int maxCount;

    /**
     * 판매 수량 (결제 완료된 수량 합). 결제 승인 때 늘고 마감 전 참여 취소 때 줄어든다.
     * 한정 수량을 넘지 않도록 조건부 UPDATE로만 바꾼다. (백엔드C GroupBuyStockRepository)
     */
    @Column(name = "current_count", nullable = false)
    private int currentCount;

    /**
     * 1인당 최대 구매 수량: 회원 1명이 이 공동구매에서 결제할 수 있는 최대 수량 (관리자가 등록할 때 정함).
     * 1 이상, floor(한정 수량 / 목표 인원) 이하라서 한정 수량이 다 팔리면 참여 인원은 항상 목표 인원 이상이 된다.
     * (사재기 방지. 회원이 이미 산 수량은 PurchaseLimitService가 센다)
     */
    @Column(name = "max_per_member", nullable = false)
    private int maxPerMember;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    /**
     * 모집 상태. 마감 시각(end_at)이 지나거나 한정 수량이 다 팔리면(C29) close()로 SUCCESS/FAILED로 바꾼다.
     * 일찍 마감돼도 end_at(예정 마감 시각)은 그대로 두므로, 마감 여부는 이 값으로 판단한다.
     */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private GroupBuyStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "shipping_status", nullable = false, length = 20)
    private ShippingStatus shippingStatus;

    /**
     * 배송 완료 시각 (배송 전에는 null). 배송 단계가 DELIVERED로 바뀔 때 changeShippingStatus가 기록한다.
     * 백엔드C의 7일 자동 구매 확정에 쓰임.
     */
    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    /**
     * 제주·도서산간 배송 가능 여부 (기본 true). 안내·상품 목록 필터(shippingRegion=REMOTE)용이고 배송비·주문에는 쓰지 않는다.
     * 열은 일부러 nullable이다: ddl-auto: update가 열을 붙일 때 기존 행이 false(배송 불가)가 아니라 NULL이 되고,
     * RemoteAreaShippableBackfill이 시작할 때 NULL을 true로 채운다. 그 전에도 NULL은 true로 본다(isRemoteAreaShippable, 필터).
     */
    @Getter(AccessLevel.NONE)
    @Column(name = "remote_area_shippable")
    private Boolean remoteAreaShippable;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private GroupBuy(Product product, String originCountry, int itemPrice, int totalShippingFee,
                     int soloShippingFee, ShippingFeeTiers tiers, int targetCount, int maxCount, int maxPerMember,
                     LocalDateTime startAt, LocalDateTime endAt, boolean remoteAreaShippable) {
        this.product = product;
        this.originCountry = originCountry == null ? null : originCountry.trim();
        this.itemPrice = itemPrice;
        this.totalShippingFee = totalShippingFee;
        this.soloShippingFee = soloShippingFee;
        this.shippingFeeTier1 = tiers.tier1();
        this.shippingFeeTier2 = tiers.tier2();
        this.shippingFeeTier3 = tiers.tier3();
        this.targetCount = targetCount;
        this.participantCount = 0;
        this.maxCount = maxCount;
        this.currentCount = 0;
        this.maxPerMember = maxPerMember;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = GroupBuyStatus.OPEN;
        this.shippingStatus = ShippingStatus.NONE;
        this.remoteAreaShippable = remoteAreaShippable;
    }

    /**
     * 공동구매 등록 (모집 중 상태, 참여 인원·판매 수량 0으로 시작).
     * 원산지는 앞뒤 공백을 지우고 저장한다 (관리자 등록·자동 오픈 모두 이 메서드를 거친다).
     * 1인당 최대 구매 수량의 범위(1 ~ maxAllowedPerMember)와 구간 배송비 순서는 GroupBuyService가 등록 전에 확인한다.
     */
    public static GroupBuy create(Product product, String originCountry, int itemPrice, int totalShippingFee,
                                  int soloShippingFee, ShippingFeeTiers tiers, int targetCount, int maxCount,
                                  int maxPerMember, LocalDateTime startAt, LocalDateTime endAt) {
        return create(product, originCountry, itemPrice, totalShippingFee, soloShippingFee, tiers,
                targetCount, maxCount, maxPerMember, startAt, endAt, true);
    }

    /** 제주·도서산간 배송 가능 여부를 정해서 등록 (위 create는 true로 등록: 자동 오픈·dev 시연 데이터 등) */
    public static GroupBuy create(Product product, String originCountry, int itemPrice, int totalShippingFee,
                                  int soloShippingFee, ShippingFeeTiers tiers, int targetCount, int maxCount,
                                  int maxPerMember, LocalDateTime startAt, LocalDateTime endAt,
                                  boolean remoteAreaShippable) {
        return new GroupBuy(product, originCountry, itemPrice, totalShippingFee, soloShippingFee, tiers,
                targetCount, maxCount, maxPerMember, startAt, endAt, remoteAreaShippable);
    }

    /** 제주·도서산간 배송 가능 여부. 열이 생기기 전부터 있던 행(NULL, 보정 전)도 가능(true)으로 본다 */
    public boolean isRemoteAreaShippable() {
        return !Boolean.FALSE.equals(remoteAreaShippable);
    }

    /**
     * 1인당 최대 구매 수량의 상한 = floor(한정 수량 / 목표 인원).
     * 1인당 L개까지만 살 수 있으면, 한정 수량 M이 다 팔렸을 때 참여 인원 P는 P x L ≥ M 이므로
     * P ≥ M / L ≥ M / floor(M / T) ≥ T (목표 인원). 즉 매진이면 항상 목표 달성이다.
     */
    public static int maxAllowedPerMember(int maxCount, int targetCount) {
        return targetCount <= 0 ? 0 : maxCount / targetCount;
    }

    /** 등록할 때 정한 인원 구간별 1인 배송비 */
    public ShippingFeeTiers getShippingFeeTiers() {
        return new ShippingFeeTiers(shippingFeeTier1, shippingFeeTier2, shippingFeeTier3);
    }

    /** 참여 인원이 participants명일 때 구간의 1인 배송비 (구간을 정하는 곳은 여기 한 곳) */
    public int shippingFeeFor(int participants) {
        return getShippingFeeTiers().feeFor(participants);
    }

    /**
     * 참여할 때 내는 1인 배송비 = 본인을 포함한 인원의 구간 배송비.
     * 이미 참여 중인 회원(결제 완료 주문이 있음)이면 인원이 늘지 않으므로 지금 인원의 구간.
     */
    public int joinShippingFee(boolean alreadyParticipating) {
        return shippingFeeFor(alreadyParticipating ? participantCount : participantCount + 1);
    }

    /**
     * 1인당 배송비 (응답·절감액 계산용). 마감해 확정 배송비가 있으면 그 값,
     * 아니면 지금 새로 참여하면 내는 구간 배송비 (참여 인원 + 1명 기준).
     */
    public int getPerPersonShippingFee() {
        return finalShippingFee != null ? finalShippingFee : joinShippingFee(false);
    }

    /**
     * 배송비가 실제로 내려가는 다음 구간까지 더 필요한 참여 인원 (모집 중이 아니거나 더 내려갈 구간이 없으면 null).
     * 지금 인원 구간과 배송비가 같은 구간은 건너뛴다. 예: 12,000 / 12,000 / 9,000에 0~19명이면 20명까지 남은 인원.
     * 세 구간이 모두 같으면(고정 배송비) 늘 null.
     */
    public Integer getNextTierParticipantsNeeded() {
        if (status != GroupBuyStatus.OPEN) {
            return null;
        }
        int currentFee = shippingFeeFor(participantCount);
        for (Integer next = ShippingFeeTiers.nextTierMinParticipants(participantCount); next != null;
                next = ShippingFeeTiers.nextTierMinParticipants(next)) {
            if (shippingFeeFor(next) < currentFee) {
                return next - participantCount;
            }
        }
        return null;
    }

    /** 배송비가 내려가는 다음 구간의 1인 배송비 (그런 구간이 없으면 null) */
    public Integer getNextTierShippingFee() {
        Integer needed = getNextTierParticipantsNeeded();
        return needed == null ? null : shippingFeeFor(participantCount + needed);
    }

    /** 혼자 살 때보다 절약되는 배송비 */
    public int getSavedShippingFee() {
        return Math.max(0, soloShippingFee - getPerPersonShippingFee());
    }

    /**
     * 배송비 절감률(%) = 절감액 / 개별 배송비 x 100, 내림 (실제보다 크게 보이지 않게).
     * 예: 개별 38,000원 → 1인 9,500원이면 75. 개별 배송비가 0이면 0.
     */
    public int getSavingRate() {
        if (soloShippingFee <= 0) {
            return 0;
        }
        return (int) ((long) getSavedShippingFee() * 100 / soloShippingFee);
    }

    /** 남은 수량 = 한정 수량(max_count) - 판매 수량(current_count) */
    public int getRemainingQuantity() {
        return maxCount - currentCount;
    }

    /** 달성률(%) = 현재 참여 인원 / 목표 인원. 100을 넘을 수 있다. */
    public int getAchievementRate() {
        return participantCount * 100 / targetCount;
    }

    /** 지금 담거나 참여할 수 있는지 (모집 중이고 기간 안) */
    public boolean isPurchasable(LocalDateTime now) {
        return status == GroupBuyStatus.OPEN && !now.isBefore(startAt) && now.isBefore(endAt);
    }

    /** 한정 수량이 다 팔렸는지 (판매 수량 ≥ 한정 수량) */
    public boolean isSoldOut() {
        return currentCount >= maxCount;
    }

    /** 지금 마감할 수 있는지: 모집 중이고, 마감 시각이 지났거나 한정 수량이 다 팔림 (C29) */
    public boolean isClosable(LocalDateTime now) {
        return status == GroupBuyStatus.OPEN && (!now.isBefore(endAt) || isSoldOut());
    }

    /**
     * 마감 처리. 마감 결과는 여기서만 정한다 (마감 시각 마감·매진 마감 모두 같은 규칙).
     * 참여 인원이 목표 인원 이상이면 SUCCESS(최종 인원의 구간으로 확정 배송비 저장), 미달이면 FAILED. (실패한 공동구매의 환불은 스케줄러가 이어서 한다)
     * 한정 수량이 다 팔렸는데 인원이 미달인 경우도 FAILED다. 1인당 최대 구매 수량(max_per_member)이 있어 새 공동구매에서는
     * 생기지 않지만, 제한이 생기기 전 데이터처럼 1인당 수량을 넘게 팔린 경우를 위해 남겨 둔다.
     */
    public void close() {
        if (status != GroupBuyStatus.OPEN) {
            throw new IllegalStateException("모집 중인 공동구매만 마감할 수 있습니다: " + status);
        }
        this.status = participantCount >= targetCount ? GroupBuyStatus.SUCCESS : GroupBuyStatus.FAILED;
        if (status == GroupBuyStatus.SUCCESS) {
            // 최종 인원으로 구간을 확정한다. 마감은 OPEN에서 한 번만 일어나므로 이후 바뀌지 않는다
            this.finalShippingFee = shippingFeeFor(participantCount);
        }
    }

    /**
     * 판매 중단(외부에서 없어진 상품)으로 모집을 끝낸다. OPEN일 때만 FAILED로 바꾸고(확정 배송비 없음) true,
     * 이미 끝났으면(SUCCESS·배송 중·FAILED) 그대로 두고 false. 참여자 환불은 기존 실패 환불 스케줄러가 한다.
     */
    public boolean failForDiscontinued() {
        if (status != GroupBuyStatus.OPEN) {
            return false;
        }
        this.status = GroupBuyStatus.FAILED;
        return true;
    }

    /** 배송 단계를 next로 바꿀 수 있는지: 목표 달성(SUCCESS)한 공동구매만, 바로 다음 단계로만 (건너뛰기·되돌리기 불가) */
    public boolean canChangeShippingStatusTo(ShippingStatus next) {
        return status == GroupBuyStatus.SUCCESS && next != null && next.isNextOf(shippingStatus);
    }

    /** 배송 단계 변경 (관리자, 백엔드C). DELIVERED가 되면 배송 완료 시각을 남긴다. */
    public void changeShippingStatus(ShippingStatus next, LocalDateTime now) {
        if (!canChangeShippingStatusTo(next)) {
            throw new IllegalStateException(
                    "배송 단계를 바꿀 수 없습니다: " + status + " / " + shippingStatus + " -> " + next);
        }
        this.shippingStatus = next;
        if (next == ShippingStatus.DELIVERED) {
            this.deliveredAt = now;
        }
    }
}
