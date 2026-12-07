package com.shop.domain.product.repository;

import com.shop.domain.product.entity.Product;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** 상품 목록 (categoryId가 null이면 전체). 카테고리를 함께 가져와 N+1을 막는다. */
    @Query(value = "select p from Product p join fetch p.category"
            + " where (:categoryId is null or p.category.id = :categoryId)",
            countQuery = "select count(p) from Product p"
                    + " where (:categoryId is null or p.category.id = :categoryId)")
    Page<Product> findAllWithCategory(@Param("categoryId") Long categoryId, Pageable pageable);

    @Query("select p from Product p join fetch p.category where p.id = :productId")
    Optional<Product> findWithCategoryById(@Param("productId") Long productId);
}
