package com.shop.domain.external.refresh;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 외부 상품 갱신 상태 (external_product_sync). 외부에서 가져온 상품(자동·수동) 하나에 한 줄.
 * Discogs 약관: 고객에게 보여 주는 데이터는 6시간 안에 갱신해야 해서, 마지막으로 외부 API를 읽은 시각을 남긴다.
 * product 테이블(백엔드B)은 건드리지 않는다.
 * <p>
 * syncedName·syncedDescription: 우리가 마지막으로 외부 데이터에서 만들어 넣은 값. 상품의 지금 값이 이것과 같을 때만
 * 외부 변경을 반영한다 (관리자가 고친 이름·직접 쓴 설명은 덮어쓰지 않는다). syncedDescription이 null이면 설명은 갱신하지 않는다.
 */
@Getter
@Entity
@Table(name = "external_product_sync",
        uniqueConstraints = @UniqueConstraint(name = "uk_external_product_sync_product", columnNames = "product_id"),
        indexes = @Index(name = "idx_external_product_sync_status_checked", columnList = "status, last_checked_at"))
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalProductSync {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "external_product_sync_id")
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "external_source", nullable = false, length = 20)
    private String externalSource;

    @Column(name = "external_id", nullable = false, length = 50)
    private String externalId;

    @Column(name = "synced_name", length = 100)
    private String syncedName;

    @Column(name = "synced_description", columnDefinition = "TEXT")
    private String syncedDescription;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 10)
    private SyncStatus status;

    /** 마지막으로 외부 API를 성공적으로 읽은 시각 (없으면 아직 한 번도 안 읽음) */
    @Column(name = "last_checked_at")
    private LocalDateTime lastCheckedAt;

    /** 마지막으로 이름·설명을 실제로 바꾼 시각 */
    @Column(name = "last_changed_at")
    private LocalDateTime lastChangedAt;

    /** 연속 HTTP 404 수 (성공하면 0) */
    @Column(name = "not_found_count", nullable = false)
    private int notFoundCount;

    /** 연속 실패 수 (404 제외, 성공하면 0) */
    @Column(name = "fail_count", nullable = false)
    private int failCount;

    @Column(name = "gone_at")
    private LocalDateTime goneAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public enum SyncStatus {
        /** 갱신 대상 */
        ACTIVE,
        /** 외부에서 없어짐 (404 연속). 상품은 판매 중단, 더 이상 갱신하지 않음 */
        GONE
    }

    /**
     * 가져오기 직후 (외부 데이터를 막 읽었으므로 lastCheckedAt = 지금).
     * syncedDescription: 설명을 자동으로 만들었으면 그 값, 관리자가 직접 썼으면 null.
     */
    public static ExternalProductSync imported(Long productId, String source, String externalId, String name,
                                               String autoDescription, LocalDateTime now) {
        ExternalProductSync sync = create(productId, source, externalId, name, autoDescription);
        sync.lastCheckedAt = now;
        return sync;
    }

    /** 이 기능 전에 가져온 상품 (아직 안 읽음 → 가장 먼저 갱신). 설명은 첫 갱신 때 자동 설명과 같으면 관리 대상으로 삼는다 */
    public static ExternalProductSync backfill(Long productId, String source, String externalId, String name) {
        return create(productId, source, externalId, name, null);
    }

    private static ExternalProductSync create(Long productId, String source, String externalId, String name,
                                              String syncedDescription) {
        ExternalProductSync sync = new ExternalProductSync();
        sync.productId = productId;
        sync.externalSource = source;
        sync.externalId = externalId;
        sync.syncedName = name;
        sync.syncedDescription = syncedDescription;
        sync.status = SyncStatus.ACTIVE;
        return sync;
    }

    /** 외부 API를 읽음. 바꾼 값(같으면 그대로)을 기록하고 실패 수를 0으로 */
    public void checked(String syncedName, String syncedDescription, boolean changed, LocalDateTime now) {
        this.syncedName = syncedName;
        this.syncedDescription = syncedDescription;
        this.lastCheckedAt = now;
        if (changed) {
            this.lastChangedAt = now;
        }
        this.notFoundCount = 0;
        this.failCount = 0;
    }

    /** HTTP 404. 연속 횟수를 돌려준다 */
    public int notFound() {
        this.notFoundCount++;
        return notFoundCount;
    }

    public void gone(LocalDateTime now) {
        this.status = SyncStatus.GONE;
        this.goneAt = now;
    }

    public void failed() {
        this.failCount++;
    }
}
