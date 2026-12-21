package com.shop.domain.review.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 리뷰 사진 (리뷰당 최대 5장, product_image와 같은 모양).
 * Review 쪽에는 컬렉션을 두지 않는다: 리뷰 목록 페이지 조회에서 fetch join과 페이징이 부딪히지 않게,
 * 사진은 리뷰 ID 목록으로 한 번에 따로 조회한다 (ReviewImageRepository.findAllByReviewIdIn).
 */
@Getter
@Entity
@Table(name = "review_image", indexes = @Index(name = "idx_review_image_review", columnList = "review_id, sort_order"))
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "image_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "review_id", nullable = false)
    private Review review;

    @Column(name = "image_url", nullable = false, length = 500)
    private String imageUrl;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private ReviewImage(Review review, String imageUrl, int sortOrder) {
        this.review = review;
        this.imageUrl = imageUrl;
        this.sortOrder = sortOrder;
    }

    public static ReviewImage create(Review review, String imageUrl, int sortOrder) {
        return new ReviewImage(review, imageUrl, sortOrder);
    }
}
