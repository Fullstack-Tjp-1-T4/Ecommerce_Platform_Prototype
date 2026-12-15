package com.shop.domain.external.autoimport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 스케줄러가 자동으로 가져온 상품 표시 (external_auto_import). product 테이블(백엔드B)은 건드리지 않고
 * 자동 가져오기분만 이 표에 한 줄씩 남긴다. 상품·커버 이미지·이 줄은 한 트랜잭션에서 같이 저장된다.
 * 직접(관리자) 가져온 상품은 product.external_source만 있고 이 표에는 없다.
 */
@Getter
@Entity
@Table(name = "external_auto_import",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_external_auto_import_product", columnNames = "product_id")})
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalAutoImport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "external_auto_import_id")
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "external_source", nullable = false, length = 20)
    private String externalSource;

    @Column(name = "external_id", nullable = false, length = 50)
    private String externalId;

    /** 가져올 때의 한글 원산지 (예: "일본", 매핑에 없으면 원문). 공동구매 originCountry에 쓴다. 없으면 null */
    @Column(name = "origin_country", length = 50)
    private String originCountry;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 갱신 때 외부 국가가 바뀌면 */
    public void changeOriginCountry(String originCountry) {
        this.originCountry = originCountry;
    }

    public static ExternalAutoImport create(Long productId, String externalSource, String externalId,
                                            String originCountry) {
        ExternalAutoImport row = new ExternalAutoImport();
        row.productId = productId;
        row.externalSource = externalSource;
        row.externalId = externalId;
        row.originCountry = originCountry;
        return row;
    }
}
