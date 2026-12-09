package com.shop.domain.product.entity;

import com.shop.domain.category.entity.Category;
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
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 상품 엔티티 (테이블: product).
 * avg_rating, review_count는 리뷰가 등록·수정·삭제될 때 ReviewService가 updateRating으로 갱신한다.
 */
@Getter
@Entity
@Table(name = "product")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "product_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "thumbnail_url", length = 500)
    private String thumbnailUrl;

    /** 상품 상태: 신상(NEW) / 중고(USED) */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "item_condition", nullable = false, length = 10)
    private ItemCondition itemCondition;

    /** 단종 여부 (신상·중고와 별개). 판매를 멈출 때 삭제 대신 true로 바꾼다. */
    @Column(name = "is_discontinued", nullable = false)
    private boolean isDiscontinued;

    @Column(name = "avg_rating", nullable = false, precision = 2, scale = 1)
    private BigDecimal avgRating;

    @Column(name = "review_count", nullable = false)
    private int reviewCount;

    private Product(Category category, String name, String description, String thumbnailUrl,
                    ItemCondition itemCondition) {
        this.category = category;
        this.name = name;
        this.description = blankToNull(description);
        this.thumbnailUrl = blankToNull(thumbnailUrl);
        this.itemCondition = itemCondition;
        this.isDiscontinued = false;
        this.avgRating = BigDecimal.ZERO.setScale(1);
        this.reviewCount = 0;
    }

    public static Product create(Category category, String name, String description, String thumbnailUrl,
                                 ItemCondition itemCondition) {
        return new Product(category, name, description, thumbnailUrl, itemCondition);
    }

    /**
     * 상품 정보 수정 (관리자). null인 값은 바꾸지 않는다.
     * description·thumbnailUrl은 빈 문자열("")을 주면 값을 지운다(null로 저장).
     */
    public void update(Category category, String name, String description, String thumbnailUrl,
                       ItemCondition itemCondition) {
        if (category != null) {
            this.category = category;
        }
        if (name != null) {
            this.name = name;
        }
        if (description != null) {
            this.description = blankToNull(description);
        }
        if (thumbnailUrl != null) {
            this.thumbnailUrl = blankToNull(thumbnailUrl);
        }
        if (itemCondition != null) {
            this.itemCondition = itemCondition;
        }
    }

    /** 단종 처리(true) 또는 판매 재개(false) */
    public void changeDiscontinued(boolean discontinued) {
        this.isDiscontinued = discontinued;
    }

    /** 썸네일이 비어 있을 때만 지정한다 (이미지 업로드 시 첫 이미지). 이미 있으면 그대로 둔다 */
    public void assignThumbnailIfEmpty(String thumbnailUrl) {
        if (this.thumbnailUrl == null) {
            this.thumbnailUrl = thumbnailUrl;
        }
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    /** 리뷰 평균 평점·개수 갱신 (ReviewService에서만 호출) */
    public void updateRating(BigDecimal avgRating, int reviewCount) {
        this.avgRating = avgRating;
        this.reviewCount = reviewCount;
    }
}
