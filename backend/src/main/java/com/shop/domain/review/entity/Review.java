package com.shop.domain.review.entity;

import com.shop.domain.member.entity.Member;
import com.shop.domain.product.entity.Product;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 리뷰 (테이블: review). 구매 확정된 주문 상품당 1개만 작성한다. 평점은 1~5 하나.
 */
@Getter
@Entity
@Table(name = "review")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Review extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "review_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /**
     * 주문 상품 ID (주문 상품당 리뷰 1개).
     * TODO: order_item(주문 상품)은 백엔드C 담당이고 아직 엔티티가 없어 FK 없이 Long으로만 저장. order_item 엔티티가 생기면 연관관계로 바꿀 것.
     */
    @Column(name = "order_item_id", nullable = false, unique = true)
    private Long orderItemId;

    /** 평점 1~5 */
    @Column(nullable = false)
    private int rating;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    private Review(Member member, Product product, Long orderItemId, int rating, String content) {
        this.member = member;
        this.product = product;
        this.orderItemId = orderItemId;
        this.rating = rating;
        this.content = content;
    }

    public static Review create(Member member, Product product, Long orderItemId, int rating, String content) {
        return new Review(member, product, orderItemId, rating, content);
    }

    public void update(int rating, String content) {
        this.rating = rating;
        this.content = content;
    }

    public boolean isWrittenBy(Long memberId) {
        return member.getId().equals(memberId);
    }
}
