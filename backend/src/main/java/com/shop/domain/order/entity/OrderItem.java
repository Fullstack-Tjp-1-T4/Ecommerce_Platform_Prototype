package com.shop.domain.order.entity;

import com.shop.domain.groupbuy.entity.GroupBuy;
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

    /** 주문 당시 1인당 배송비 = CEIL(배송비 총액 ÷ 목표 인원). 마감 후 차액 정산은 하지 않는다. (12장 C26) */
    @Column(name = "shipping_fee", nullable = false)
    private int shippingFee;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private OrderItemStatus status;

    private OrderItem(Order order, GroupBuy groupBuy, int quantity) {
        this.order = order;
        this.groupBuy = groupBuy;
        this.quantity = quantity;
        this.itemPrice = groupBuy.getItemPrice();
        this.shippingFee = groupBuy.getPerPersonShippingFee();
        this.status = OrderItemStatus.ORDERED;
    }

    /** Order.addItem에서만 만든다. */
    static OrderItem create(Order order, GroupBuy groupBuy, int quantity) {
        return new OrderItem(order, groupBuy, quantity);
    }

    /** 이 줄의 결제 금액 = 단가 × 수량 + 1인당 배송비 */
    public int getAmount() {
        return Math.addExact(Math.multiplyExact(itemPrice, quantity), shippingFee);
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
