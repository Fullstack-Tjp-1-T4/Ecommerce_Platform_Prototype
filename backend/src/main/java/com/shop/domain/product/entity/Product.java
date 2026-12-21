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
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.util.Collection;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 상품 엔티티 (테이블: product).
 * avg_rating, review_count는 리뷰가 등록·수정·삭제될 때 ReviewService가 updateRating으로 갱신한다.
 * external_source·external_id·external_url은 외부 상품(Discogs 등)에서 가져온 상품의 출처다. 직접 등록한 상품은 모두 null이고,
 * (external_source, external_id) 유니크 제약은 null끼리 겹쳐도 되므로 직접 등록한 상품에는 영향이 없다. (백엔드A 외부 상품 가져오기)
 */
@Getter
@Entity
@Table(name = "product", uniqueConstraints = @UniqueConstraint(
        name = "uk_product_external", columnNames = {"external_source", "external_id"}))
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

    /** 외부 상품 출처 이름 (예: "discogs"). 직접 등록한 상품은 null */
    @Column(name = "external_source", length = 20)
    private String externalSource;

    /** 외부 상품 ID (예: Discogs release ID). 직접 등록한 상품은 null */
    @Column(name = "external_id", length = 50)
    private String externalId;

    /** 외부 상품 페이지 주소 (출처 표시 링크). 직접 등록한 상품은 null */
    @Column(name = "external_url", length = 500)
    private String externalUrl;

    /**
     * 음반 형식 (가격 계산용, 외부에서 가져온 상품만). 직접 등록했거나 이 기능 전에 가져온 상품은 null(= 그 외 형식 1장).
     * media_quantity·is_limited·is_box_set도 같다. (백엔드B, GroupBuyPricingPolicy)
     */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "media_format", length = 10)
    private MediaFormat mediaFormat;

    /** 기준 형식의 장수 */
    @Column(name = "media_quantity")
    private Integer mediaQuantity;

    /** 한정판(Limited Edition)이거나 컬러 음반 */
    @Column(name = "is_limited")
    private Boolean isLimited;

    /** 박스세트 */
    @Column(name = "is_box_set")
    private Boolean isBoxSet;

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
     * 외부 상품에서 가져와 등록 (관리자). 썸네일은 비워 두고(외부 이미지는 저장하지 않음) 등록 후 이미지 업로드로 채운다.
     */
    public static Product createExternal(Category category, String name, String description,
                                         ItemCondition itemCondition, String externalSource, String externalId,
                                         String externalUrl, MediaInfo mediaInfo) {
        Product product = new Product(category, name, description, null, itemCondition);
        product.externalSource = externalSource;
        product.externalId = externalId;
        product.externalUrl = blankToNull(externalUrl);
        if (mediaInfo != null) {
            product.mediaFormat = mediaInfo.format();
            product.mediaQuantity = mediaInfo.quantity();
            product.isLimited = mediaInfo.limited();
            product.isBoxSet = mediaInfo.boxSet();
        }
        return product;
    }

    /**
     * 형식 정보를 외부 최신 값으로 바꾼다 (외부 상품 갱신이 부른다). 값이 같으면 그대로 두고 false.
     * 이 기능 전에 가져와 비어 있던 상품도 여기서 채워진다.
     */
    public boolean changeMediaInfo(MediaInfo mediaInfo) {
        if (mediaInfo == null || (mediaFormat != null && mediaInfo.equals(getMediaInfo()))) {
            return false;
        }
        this.mediaFormat = mediaInfo.format();
        this.mediaQuantity = mediaInfo.quantity();
        this.isLimited = mediaInfo.limited();
        this.isBoxSet = mediaInfo.boxSet();
        return true;
    }

    /** 형식 정보가 저장돼 있는지 (없으면 자동 오픈 대상이 아니다) */
    public boolean hasMediaInfo() {
        return mediaFormat != null;
    }

    /** 가격 계산용 형식 정보. 저장된 값이 없으면 MediaInfo.UNKNOWN (그 외 형식 1장) */
    public MediaInfo getMediaInfo() {
        if (mediaFormat == null) {
            return MediaInfo.UNKNOWN;
        }
        return new MediaInfo(mediaFormat, mediaQuantity == null ? 1 : mediaQuantity, Boolean.TRUE.equals(isLimited),
                Boolean.TRUE.equals(isBoxSet));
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

    /**
     * 지운 이미지가 썸네일이었으면 다음 썸네일로 바꾼다 (남은 이미지가 없으면 null).
     * 썸네일이 다른 주소(예: 수정 API로 넣은 외부 주소)면 그대로 둔다
     */
    public void replaceThumbnailIfDeleted(String deletedImageUrl, String nextThumbnailUrl) {
        if (deletedImageUrl != null && deletedImageUrl.equals(this.thumbnailUrl)) {
            this.thumbnailUrl = nextThumbnailUrl;
        }
    }

    /**
     * 사진 순서를 바꾼 뒤 썸네일을 새 첫 사진으로 맞춘다.
     * 썸네일이 비어 있거나 이 상품의 사진 중 하나일 때만 바꾸고,
     * 사진 목록에 없는 주소(예: 수정 API로 넣은 외부 주소)면 관리자가 직접 정한 값이라 그대로 둔다
     */
    public void replaceThumbnailOnReorder(Collection<String> imageUrls, String firstImageUrl) {
        if (this.thumbnailUrl == null || imageUrls.contains(this.thumbnailUrl)) {
            this.thumbnailUrl = firstImageUrl;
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
