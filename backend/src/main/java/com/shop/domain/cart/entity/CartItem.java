package com.shop.domain.cart.entity;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.member.entity.Member;
import com.shop.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 장바구니 항목 (테이블: cart_item).
 * 한 회원은 같은 공동구매를 한 줄로만 담는다. (UNIQUE(member_id, group_buy_id), 다시 담으면 수량이 더해진다)
 */
@Getter
@Entity
@Table(name = "cart_item", uniqueConstraints = @UniqueConstraint(
        name = "uk_cart_item_member_group_buy", columnNames = {"member_id", "group_buy_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "cart_item_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_buy_id", nullable = false)
    private GroupBuy groupBuy;

    @Column(nullable = false)
    private int quantity;

    private CartItem(Member member, GroupBuy groupBuy, int quantity) {
        this.member = member;
        this.groupBuy = groupBuy;
        this.quantity = quantity;
    }

    public static CartItem create(Member member, GroupBuy groupBuy, int quantity) {
        return new CartItem(member, groupBuy, quantity);
    }

    /** 이미 담긴 공동구매를 다시 담을 때 수량을 더한다. */
    public void addQuantity(int quantity) {
        this.quantity += quantity;
    }

    /** 수량 변경 */
    public void changeQuantity(int quantity) {
        this.quantity = quantity;
    }

    public boolean isOwnedBy(Long memberId) {
        return member.getId().equals(memberId);
    }
}
