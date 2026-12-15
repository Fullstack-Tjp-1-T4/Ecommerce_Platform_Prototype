package com.shop.domain.groupbuy.repository;

import com.shop.domain.groupbuy.autoopen.AutoOpenCandidate;
import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupBuyRepository extends JpaRepository<GroupBuy, Long> {

    /** 공동구매 목록 (status, productId가 null이면 조건 없음). 상품을 함께 가져와 N+1을 막는다. */
    @Query(value = "select g from GroupBuy g join fetch g.product"
            + " where (:status is null or g.status = :status)"
            + " and (:productId is null or g.product.id = :productId)",
            countQuery = "select count(g) from GroupBuy g"
                    + " where (:status is null or g.status = :status)"
                    + " and (:productId is null or g.product.id = :productId)")
    Page<GroupBuy> search(@Param("status") GroupBuyStatus status, @Param("productId") Long productId,
                          Pageable pageable);

    /** 상품의 대표 공동구매 = 가장 최근 1건 (상품 목록의 대표 공동구매와 같은 기준: id가 가장 큰 것) */
    Optional<GroupBuy> findFirstByProductIdOrderByIdDesc(Long productId);

    /** 상품명으로 가장 최근 공동구매 1건 (dev 시연 주문·리뷰 시드에서 시연 공동구매를 찾을 때만 쓴다) */
    Optional<GroupBuy> findFirstByProductNameOrderByIdDesc(String productName);

    /** 상품에 해당 상태의 공동구매가 있는지 (등록 시 OPEN 중복 확인) */
    boolean existsByProductIdAndStatus(Long productId, GroupBuyStatus status);

    @Query("select g from GroupBuy g join fetch g.product where g.id = :groupBuyId")
    Optional<GroupBuy> findWithProductById(@Param("groupBuyId") Long groupBuyId);

    /** 상품의 OPEN 공동구매를 잠그고 가져온다 (판매 중단 때 FAILED로 바꾸기 위해. 보통 0~1개) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GroupBuy g where g.product.id = :productId"
            + " and g.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.OPEN order by g.id")
    List<GroupBuy> findOpenByProductIdForUpdate(@Param("productId") Long productId);

    /**
     * 공동구매 자동 오픈 대상: 자동 가져온 외부 상품(external_auto_import) 중 단종이 아니고 OPEN 공동구매가 없는 상품
     * (오래 가져온 것부터). 관리자가 직접 가져온 상품은 external_auto_import에 없어서 빠진다.
     * 형식 정보(media_format)가 없는 상품(이 기능 전에 가져온 상품)도 빠진다. 외부 상품 갱신이 채우면 그다음 실행에서 열린다.
     */
    @Query("select new com.shop.domain.groupbuy.autoopen.AutoOpenCandidate(a.productId, a.originCountry)"
            + " from ExternalAutoImport a, Product p"
            + " where p.id = a.productId and p.isDiscontinued = false and p.mediaFormat is not null"
            + " and not exists (select g.id from GroupBuy g where g.product.id = a.productId"
            + " and g.status = com.shop.domain.groupbuy.entity.GroupBuyStatus.OPEN)"
            + " order by a.id")
    List<AutoOpenCandidate> findAutoOpenCandidates(Pageable pageable);
}
