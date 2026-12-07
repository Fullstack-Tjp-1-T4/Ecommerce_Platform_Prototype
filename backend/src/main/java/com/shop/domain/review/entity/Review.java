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
 * 리뷰 (테이블: review). 구매 확정된 본인 주문에 대해 주문당 1개만 작성한다. 평점은 1~5 하나.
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
     * 주문 ID (주문당 리뷰 1개).
     * TODO: 주문 테이블(orders)은 백엔드C 담당이라 아직 FK 없이 숫자로만 저장. 주문 엔티티가 생기면 연관관계로 바꿀 것.
     */
    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    /** 평점 1~5 */
    @Column(nullable = false)
    private int rating;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    private Review(Member member, Product product, Long orderId, int rating, String content) {
        this.member = member;
        this.product = product;
        this.orderId = orderId;
        this.rating = rating;
        this.content = content;
    }

    public static Review create(Member member, Product product, Long orderId, int rating, String content) {
        return new Review(member, product, orderId, rating, content);
    }

    public void update(int rating, String content) {
        this.rating = rating;
        this.content = content;
    }

    public boolean isWrittenBy(Long memberId) {
        return member.getId().equals(memberId);
    }
}
