package com.shop.domain.groupbuy.repository;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
