package com.shop.domain.external.refresh;

import com.shop.domain.external.refresh.ExternalProductSync.SyncStatus;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExternalProductSyncRepository extends JpaRepository<ExternalProductSync, Long> {

    /** 갱신할 차례인 줄: ACTIVE이고 한 번도 안 읽었거나 before보다 오래됨. 안 읽은 것 → 오래된 것 순 */
    @Query("select s from ExternalProductSync s where s.status = :status"
            + " and (s.lastCheckedAt is null or s.lastCheckedAt < :before)"
            + " order by case when s.lastCheckedAt is null then 0 else 1 end, s.lastCheckedAt, s.id")
    List<ExternalProductSync> findDue(@Param("status") SyncStatus status, @Param("before") LocalDateTime before,
                                      Pageable pageable);

    /** ACTIVE 중 before보다 오래 갱신 안 된 수 (6시간 넘은 수 경고용) */
    @Query("select count(s) from ExternalProductSync s where s.status = :status"
            + " and (s.lastCheckedAt is null or s.lastCheckedAt < :before)")
    long countStale(@Param("status") SyncStatus status, @Param("before") LocalDateTime before);

    /** 외부 상품인데 갱신 줄이 없는 것 (이 기능 전에 가져온 상품): [productId, externalSource, externalId, name] */
    @Query("select p.id, p.externalSource, p.externalId, p.name from Product p"
            + " where p.externalSource is not null and p.externalId is not null"
            + " and not exists (select 1 from ExternalProductSync s where s.productId = p.id)"
            + " order by p.id")
    List<Object[]> findProductsWithoutSync(Pageable pageable);

    /** 외부에서 없어진 상품 목록 (최근 것부터) + OPEN 공동구매 수 */
    @Query(value = "select new com.shop.domain.external.refresh.GoneExternalProductResponse("
            + "s.productId, p.name, s.externalSource, s.externalId, p.isDiscontinued, s.goneAt,"
            + " (select count(g) from GroupBuy g where g.product.id = s.productId and g.status = :open))"
            + " from ExternalProductSync s, Product p where p.id = s.productId and s.status = :gone"
            + " order by s.goneAt desc, s.id desc",
            countQuery = "select count(s) from ExternalProductSync s where s.status = :gone")
    Page<GoneExternalProductResponse> findGone(@Param("gone") SyncStatus gone, @Param("open") GroupBuyStatus open,
                                               Pageable pageable);

    /** 외부에서 없어진 상품 중 OPEN 공동구매가 있는 상품 ID (경고 로그용) */
    @Query("select distinct s.productId from ExternalProductSync s, GroupBuy g"
            + " where g.product.id = s.productId and s.status = :gone and g.status = :open")
    List<Long> findGoneWithGroupBuyStatus(@Param("gone") SyncStatus gone, @Param("open") GroupBuyStatus open);
}
