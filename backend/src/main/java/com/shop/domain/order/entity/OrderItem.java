package com.shop.domain.order.entity;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/**
 * 주문 상품 (테이블: order_item). 주문 한 건에 공동구매 한 줄씩 들어간다.
 * 단가와 1인당 배송비는 주문할 때 공동구매에서 복사해 둔다. (나중에 공동구매 값이 바뀌어도 이 주문 금액은 그대로)
 */
@Getter
@Entity
@Table(name = "order_item")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_item_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    @Column(nullable = false)
    private int quantity;

    /** 주문 당시 상품 1개 가격 */
    @Column(name = "item_price", nullable = false)
    private int itemPrice;

    /**
     * 주문 당시 1인당 배송비 = 그때 인원 구간(본인 포함)의 배송비. 결제 승인 때 구간이 올라갔으면 ORDER_009로 막는다.
     * 목표 달성 마감 때 확정 배송비보다 많으면 차액을 부분 환불한다. (12장 C26을 인원 구간별 배송비로 변경)
     */
    @Column(name = "shipping_fee", nullable = false)
    private int shippingFee;

    /** 환불한 배송비 차액 (확정 배송비보다 더 낸 만큼. 환불 전에는 0) */
    @Column(name = "shipping_refund_amount", nullable = false)
    private int shippingRefundAmount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private OrderItemStatus status;

    /**
     * 국내 배송 택배사 (운송장 등록 전에는 null).
     * 국내 배송은 참여자(주문)마다 따로 보내고, 장바구니 주문의 공동구매마다 발송 시점이 달라 주문 상품 단위로 저장한다.
     */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20)
    private Carrier carrier;

    /** 운송장 번호 (숫자만, 등록 전에는 null). 합포장이면 여러 주문 상품에 같은 번호가 들어갈 수 있어 unique가 아니다 */
    @Column(name = "tracking_number", length = 20)
    private String trackingNumber;

    /** 운송장을 마지막으로 등록·수정·삭제한 시각 (한 번도 등록하지 않았으면 null) */
    @Column(name = "tracking_updated_at")
    private LocalDateTime trackingUpdatedAt;

    private OrderItem(Order order, GroupBuy groupBuy, int quantity, int shippingFee) {
        this.order = order;
        this.groupBuy = groupBuy;
        this.quantity = quantity;
        this.itemPrice = groupBuy.getItemPrice();
        this.shippingFee = shippingFee;
        this.shippingRefundAmount = 0;
        this.status = OrderItemStatus.ORDERED;
    }

    /** Order.addItem에서만 만든다. */
    static OrderItem create(Order order, GroupBuy groupBuy, int quantity, int shippingFee) {
        return new OrderItem(order, groupBuy, quantity, shippingFee);
    }

    /** 이 줄의 결제 금액 = 단가 × 수량 + 1인당 배송비 */
    public int getAmount() {
        return Math.addExact(Math.multiplyExact(itemPrice, quantity), shippingFee);
    }

    /** 아직 환불하지 않은 금액 = 결제 금액 - 환불한 배송비 차액 */
    public int getRefundableAmount() {
        return getAmount() - shippingRefundAmount;
    }

    /** 확정 배송비보다 더 낸 배송비 (환불할 차액). 확정 전이거나 같거나 덜 냈으면 0 */
    public int getShippingOverpaid() {
        Integer finalFee = groupBuy.getFinalShippingFee();
        return finalFee == null ? 0 : Math.max(0, shippingFee - finalFee);
    }

    /**
     * 배송비 절감액 = 혼자 살 때 배송비 - 실제로 부담하는 1인 배송비 (음수면 0). 주문 응답과 리뷰 응답이 같이 쓴다.
     * <ul>
     *   <li>실제 부담 배송비는 확정 배송비 기준: 확정 배송비가 있으면 min(낸 배송비, 확정 배송비).
     *       차액 환불 전이든 후든 같은 값이다 (환불액 = 낸 배송비 - 확정 배송비).</li>
     *   <li>확정 전(모집 중)이면 지금 낸 배송비 기준의 예상값이다. 마감 때 구간이 내려가면 더 커질 수 있다.</li>
     *   <li>배송비는 수량과 상관없이 1인 1회라 수량을 곱하지 않는다.</li>
     *   <li>절감이 없는 경우는 null: 취소·환불된 주문 상품, 승인 실패(FAILED) 주문, 모집 실패(FAILED) 공동구매
     *       (실패 공동구매의 주문 상품은 환불 스케줄러가 곧 취소한다).</li>
     * </ul>
     */
    public Integer getSavingAmount() {
        if (!isActive() || order.getStatus() == OrderStatus.FAILED
                || groupBuy.getStatus() == GroupBuyStatus.FAILED) {
            return null;
        }
        int paidShippingFee = shippingFee - getShippingOverpaid();
        return Math.max(0, groupBuy.getSoloShippingFee() - paidShippingFee);
    }

    /** 배송비 차액 환불 기록 (Order를 통해서만 바꾼다). 한 번만 한다 */
    void refundShipping(int amount) {
        if (shippingRefundAmount != 0 || amount <= 0 || amount > shippingFee) {
            throw new IllegalStateException("배송비 차액을 환불할 수 없습니다: " + shippingRefundAmount + " / " + amount);
        }
        this.shippingRefundAmount = amount;
    }

    /**
     * 운송장을 등록·수정·삭제할 수 있는지: 취소되지 않은 상품이고, 주문이 결제 완료·구매 확정이며,
     * 공동구매가 목표 달성(SUCCESS)하고 배송 준비(READY) 이후. 배송 완료·구매 확정 뒤에도 늦은 입력·오타 수정은 허용한다
     */
    public boolean isTrackingRegistrable() {
        return isActive()
                && (order.getStatus() == OrderStatus.PAID || order.getStatus() == OrderStatus.CONFIRMED)
                && groupBuy.getStatus() == GroupBuyStatus.SUCCESS
                && groupBuy.getShippingStatus() != ShippingStatus.NONE;
    }

    /**
     * 운송장 등록·수정 (덮어쓴다). 번호는 하이픈·공백을 지우고 숫자만 저장한다.
     * 형식 검사(숫자 9~14자리)는 요청 DTO에서, 상태 검사는 isTrackingRegistrable로 서비스에서 먼저 한다
     */
    public void registerTracking(Carrier carrier, String trackingNumber, LocalDateTime now) {
        if (carrier == null || trackingNumber == null || !isTrackingRegistrable()) {
            throw new IllegalStateException("운송장을 등록할 수 없는 주문 상품입니다: " + id);
        }
        this.carrier = carrier;
        this.trackingNumber = normalizeTrackingNumber(trackingNumber);
        this.trackingUpdatedAt = now;
    }

    /** 운송장 삭제 (잘못 넣은 경우) */
    public void clearTracking(LocalDateTime now) {
        if (!isTrackingRegistrable()) {
            throw new IllegalStateException("운송장을 지울 수 없는 주문 상품입니다: " + id);
        }
        this.carrier = null;
        this.trackingNumber = null;
        this.trackingUpdatedAt = now;
    }

    /** 운송장 번호에서 하이픈·공백을 지운다 (예: "6012-3456 7890" → "601234567890") */
    public static String normalizeTrackingNumber(String trackingNumber) {
        return trackingNumber == null ? null : trackingNumber.replaceAll("[\\s-]", "");
    }

    /** 택배사 조회 페이지 주소. 운송장이 없거나 조회 주소를 모르는 택배사면 null */
    public String getTrackingUrl() {
        return carrier == null ? null : carrier.trackingUrl(trackingNumber);
    }

    /** 아직 취소·환불되지 않았는지 */
    public boolean isActive() {
        return status == OrderItemStatus.ORDERED;
    }

    /** 취소·환불 (Order를 통해서만 바꾼다) */
    void cancel() {
        this.status = OrderItemStatus.CANCELED;
    }
}
