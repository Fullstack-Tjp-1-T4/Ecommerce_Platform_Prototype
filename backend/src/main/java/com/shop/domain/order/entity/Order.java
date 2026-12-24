package com.shop.domain.order.entity;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.ShippingStatus;
import com.shop.domain.member.entity.Member;
import com.shop.global.customs.CustomsCodeDecryptor;
import com.shop.global.customs.EncryptedCustomsCode;
import com.shop.global.entity.BaseTimeEntity;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 주문 (테이블: orders. ORDER는 SQL 예약어라 orders로 쓴다).
 * 금액은 주문할 때 서버가 계산해 저장하고(줄마다 단가 × 수량 + 1인당 배송비), 결제 승인 때 요청 금액과 비교한다.
 * 배송지(받는 분·연락처·주소)는 주문할 때 입력받아 여기에 저장한다. (12장 C28)
 */
@Getter
@Entity
@Table(name = "orders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends BaseTimeEntity {

    /** 토스 결제창 orderName 최대 길이 */
    private static final int ORDER_NAME_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_id")
    private Long id;

    /** 주문 번호. 토스 결제창의 orderId로 쓴다. (영문·숫자·-·_ 6~64자) */
    @Column(name = "order_number", nullable = false, unique = true, length = 64)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    /** 결제할 총액(원) */
    @Column(name = "total_price", nullable = false)
    private int totalPrice;

    @Column(name = "receiver_name", nullable = false, length = 30)
    private String receiverName;

    @Column(name = "receiver_phone", nullable = false, length = 20)
    private String receiverPhone;

    @Column(nullable = false)
    private String address;

    /**
     * 개인통관고유부호 (해외 배송 통관용). "v2:" 암호문 그대로 담고, 주문을 읽을 때 복호화하지 않는다.
     * 응답에는 getMaskedCustomsCode(), 통관 제출처럼 원문이 꼭 필요할 때만 revealCustomsCode().
     * 보관 기간이 지나면 CustomsCodeRetentionService가 마스킹 값과 함께 null로 지운다.
     * updatable = false: 삭제 전에 읽어 둔 주문을 나중에 저장해도 지운 값이 되살아나지 않는다 (저장은 주문 생성 때만).
     */
    @Getter(AccessLevel.NONE)
    @Column(name = "customs_code", length = 1024, updatable = false)
    private String customsCode;

    /** 개인통관고유부호 마스킹 값. 저장할 때 계산해 둔다 */
    @Getter(AccessLevel.NONE)
    @Column(name = "customs_code_masked", length = 20, updatable = false)
    private String maskedCustomsCode;

    /** 구매 확정 시각 */
    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> orderItems = new ArrayList<>();

    private Order(Member member, String orderNumber, String receiverName, String receiverPhone, String address) {
        this.member = member;
        this.orderNumber = orderNumber;
        this.receiverName = receiverName;
        this.receiverPhone = receiverPhone;
        this.address = address;
        this.status = OrderStatus.PENDING;
        this.totalPrice = 0;
    }

    /** 결제 대기(PENDING) 주문 생성. 주문 상품은 addItem으로 넣는다. */
    public static Order create(Member member, String orderNumber, String receiverName, String receiverPhone,
                               String address) {
        return new Order(member, orderNumber, receiverName, receiverPhone, address);
    }

    /** 개인통관고유부호 등록 (결제 대기 주문을 처음 저장하기 전에만. null이면 입력 안 함) */
    public void registerCustomsCode(EncryptedCustomsCode encrypted) {
        requireStatus(OrderStatus.PENDING);
        this.customsCode = encrypted == null ? null : encrypted.stored();
        this.maskedCustomsCode = encrypted == null ? null : encrypted.masked();
    }

    /** 응답용 마스킹 값 (예: P********9012). 없으면 null. 마스킹 값 없이 암호문만 있으면 "****" */
    public String getMaskedCustomsCode() {
        return maskedCustomsCode == null && customsCode != null ? "****" : maskedCustomsCode;
    }

    /** 원문 (통관 제출용). 응답·로그에 쓰지 않는다. 서버에 개인키가 없거나 v2 형식이 아니면 IllegalStateException */
    public String revealCustomsCode(CustomsCodeDecryptor decryptor) {
        return decryptor.decrypt(id, customsCode);
    }

    /** 공동구매 한 줄 추가 (1인 배송비는 지금 새로 참여하면 내는 구간 배송비, 마감된 공동구매면 확정 배송비) */
    public void addItem(GroupBuy groupBuy, int quantity) {
        addItem(groupBuy, quantity, groupBuy.getPerPersonShippingFee());
    }

    /** 공동구매 한 줄 추가. 주문 당시 단가와 정해진 1인 배송비를 복사해 두고 총액에 더한다. */
    public void addItem(GroupBuy groupBuy, int quantity, int shippingFee) {
        requireStatus(OrderStatus.PENDING);
        OrderItem item = OrderItem.create(this, groupBuy, quantity, shippingFee);
        orderItems.add(item);
        this.totalPrice = Math.addExact(totalPrice, item.getAmount());
    }

    public List<OrderItem> getOrderItems() {
        return Collections.unmodifiableList(orderItems);
    }

    public boolean isOwnedBy(Long memberId) {
        return member.getId().equals(memberId);
    }

    /** 토스 결제창에 보여 줄 주문 이름 (예: "AirPods Max 외 2건") */
    public String getOrderName() {
        if (orderItems.isEmpty()) {
            return "";
        }
        String first = orderItems.get(0).getGroupBuy().getProduct().getName();
        String name = orderItems.size() > 1 ? first + " 외 " + (orderItems.size() - 1) + "건" : first;
        return name.length() > ORDER_NAME_MAX_LENGTH ? name.substring(0, ORDER_NAME_MAX_LENGTH) : name;
    }

    /**
     * 아직 취소·환불되지 않은 주문 상품. 공동구매 ID 순으로 돌려준다.
     * (여러 공동구매 행을 고칠 때 항상 같은 순서로 잠가야 서로 기다리다 멈추는 일(교착)이 줄어든다)
     */
    public List<OrderItem> getActiveItems() {
        return orderItems.stream()
                .filter(OrderItem::isActive)
                .sorted(Comparator.comparing((OrderItem item) -> item.getGroupBuy().getId()))
                .toList();
    }

    /** 취소·환불되지 않은 금액 합계 (= 지금 환불할 수 있는 남은 결제 금액. 배송비 차액 환불분은 뺀다) */
    public int getActiveAmount() {
        return getActiveItems().stream().mapToInt(OrderItem::getRefundableAmount).sum();
    }

    /** 취소·환불된 금액 합계 (취소된 상품의 결제 금액 + 남은 상품의 배송비 차액 환불) */
    public int getRefundedAmount() {
        return orderItems.stream()
                .mapToInt(item -> item.isActive() ? item.getShippingRefundAmount() : item.getAmount())
                .sum();
    }

    /** 결제한 주문 상품의 배송비 차액 환불 기록 (토스 부분 취소 전에 부르고, 실패하면 함께 롤백) */
    public void refundItemShipping(OrderItem item, int amount) {
        if (!orderItems.contains(item) || !item.isActive()) {
            throw new IllegalStateException("배송비 차액을 환불할 수 없는 주문 상품입니다: " + item.getId());
        }
        item.refundShipping(amount);
    }

    /** 결제 승인 완료 */
    public void markPaid() {
        requireStatus(OrderStatus.PENDING);
        this.status = OrderStatus.PAID;
    }

    /** 승인 실패 (다시 결제하려면 주문을 새로 만든다) */
    public void markFailed() {
        requireStatus(OrderStatus.PENDING);
        this.status = OrderStatus.FAILED;
    }

    /** 주문 전체 취소 (결제 전 취소, 또는 결제 후 마감 전 참여 취소). 남은 주문 상품도 모두 취소된다. */
    public void cancel() {
        if (status != OrderStatus.PENDING && status != OrderStatus.PAID) {
            throw new IllegalStateException("취소할 수 없는 주문 상태입니다: " + status);
        }
        orderItems.forEach(OrderItem::cancel);
        this.status = OrderStatus.CANCELED;
    }

    /** 주문 상품 한 줄만 환불 (그 공동구매가 실패한 경우). 남은 상품이 없으면 주문도 CANCELED가 된다. */
    public void cancelItem(OrderItem item) {
        requireStatus(OrderStatus.PAID);
        if (!orderItems.contains(item) || !item.isActive()) {
            throw new IllegalArgumentException("이 주문의 취소되지 않은 상품이 아닙니다: " + item.getId());
        }
        item.cancel();
        if (getActiveItems().isEmpty()) {
            this.status = OrderStatus.CANCELED;
        }
    }

    /**
     * 지금 취소할 수 있는지 (12장 C32 제안: 결제 후에는 마감 전까지만).
     * 결제 대기는 언제나 취소할 수 있고, 결제 완료는 남은 상품의 공동구매가 모두 모집 중(OPEN)이고 마감 전이어야 한다.
     */
    public boolean isCancelable(LocalDateTime now) {
        if (status == OrderStatus.PENDING) {
            return true;
        }
        return status == OrderStatus.PAID && getActiveItems().stream()
                .map(OrderItem::getGroupBuy)
                .allMatch(groupBuy -> groupBuy.getStatus() == GroupBuyStatus.OPEN && now.isBefore(groupBuy.getEndAt()));
    }

    /** 구매 확정할 수 있는지: 결제 완료이고, 남은 상품의 공동구매가 모두 배송 완료(DELIVERED) */
    public boolean isConfirmable() {
        List<OrderItem> activeItems = getActiveItems();
        return status == OrderStatus.PAID && !activeItems.isEmpty() && activeItems.stream()
                .allMatch(item -> item.getGroupBuy().getShippingStatus() == ShippingStatus.DELIVERED);
    }

    /** 자동 구매 확정 대상인지: 구매 확정할 수 있고, 남은 상품이 모두 기준 시각(deliveredBefore) 이전에 배송 완료됨 */
    public boolean isAutoConfirmable(LocalDateTime deliveredBefore) {
        return isConfirmable() && getActiveItems().stream()
                .map(item -> item.getGroupBuy().getDeliveredAt())
                .allMatch(deliveredAt -> deliveredAt != null && !deliveredAt.isAfter(deliveredBefore));
    }

    /** 구매 확정 (구매자 버튼 또는 스케줄러 자동 확정) */
    public void confirmPurchase(LocalDateTime now) {
        if (!isConfirmable()) {
            throw new IllegalStateException("구매 확정할 수 없는 주문입니다: " + status);
        }
        this.status = OrderStatus.CONFIRMED;
        this.confirmedAt = now;
    }

    private void requireStatus(OrderStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("주문 상태가 " + expected + "가 아닙니다: " + status);
        }
    }
}
