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

    /** 해외 배송비 총액 (참여자가 나눠 냄) */
    @Column(name = "total_shipping_fee", nullable = false)
    private int totalShippingFee;

    /** 혼자 살 때 배송비 (절약 금액 표시용) */
    @Column(name = "solo_shipping_fee", nullable = false)
    private int soloShippingFee;

    /** 목표 인원 */
    @Column(name = "target_count", nullable = false)
    private int targetCount;

    /** 현재 참여 인원. TODO: 참여 시 증가 로직은 백엔드C 담당 */
    @Column(name = "participant_count", nullable = false)
    private int participantCount;

    /** 한정 수량 */
    @Column(name = "max_count", nullable = false)
    private int maxCount;

    /** 판매 수량. TODO: 주문 시 증가 로직은 백엔드C 담당 */
    @Column(name = "current_count", nullable = false)
    private int currentCount;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    /** TODO: 마감(end_at) 시 SUCCESS/FAILED로 바꾸는 처리는 아직 없음 */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private GroupBuyStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "shipping_status", nullable = false, length = 20)
    private ShippingStatus shippingStatus;

    /** 배송 완료 시각 (배송 전에는 null). 백엔드C의 7일 자동 구매 확정에 쓰임. TODO: 값을 넣는 로직은 백엔드C 담당 */
    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private GroupBuy(Product product, String originCountry, int itemPrice, int totalShippingFee,
                     int soloShippingFee, int targetCount, int maxCount,
                     LocalDateTime startAt, LocalDateTime endAt) {
        this.product = product;
        this.originCountry = originCountry;
        this.itemPrice = itemPrice;
        this.totalShippingFee = totalShippingFee;
        this.soloShippingFee = soloShippingFee;
        this.targetCount = targetCount;
        this.participantCount = 0;
        this.maxCount = maxCount;
        this.currentCount = 0;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = GroupBuyStatus.OPEN;
        this.shippingStatus = ShippingStatus.NONE;
    }

    /** 공동구매 등록 (모집 중 상태, 참여 인원·판매 수량 0으로 시작) */
    public static GroupBuy create(Product product, String originCountry, int itemPrice, int totalShippingFee,
                                  int soloShippingFee, int targetCount, int maxCount,
                                  LocalDateTime startAt, LocalDateTime endAt) {
        return new GroupBuy(product, originCountry, itemPrice, totalShippingFee, soloShippingFee,
                targetCount, maxCount, startAt, endAt);
    }

    /** 1인당 배송비 = 배송비 총액 / 목표 인원 (원 단위 올림, 컬럼 없이 계산) */
    public int getPerPersonShippingFee() {
        return (totalShippingFee + targetCount - 1) / targetCount;
    }

    /** 혼자 살 때보다 절약되는 배송비 */
    public int getSavedShippingFee() {
        return Math.max(0, soloShippingFee - getPerPersonShippingFee());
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
}
