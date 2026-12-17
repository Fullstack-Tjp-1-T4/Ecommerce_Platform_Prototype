package com.shop.domain.product.repository;

import com.shop.domain.product.entity.ProductImage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    List<ProductImage> findByProductIdOrderBySortOrderAsc(Long productId);

    /** 이 상품의 이미지일 때만 찾는다 (다른 상품의 이미지 id면 빈 값) */
    Optional<ProductImage> findByIdAndProductId(Long id, Long productId);

    /** 상품 이미지의 마지막 순서 번호 (이미지가 없으면 0). 새 이미지는 이 다음 번호부터 붙인다 */
    @Query("select coalesce(max(i.sortOrder), 0) from ProductImage i where i.product.id = :productId")
    int findMaxSortOrder(@Param("productId") Long productId);
}
