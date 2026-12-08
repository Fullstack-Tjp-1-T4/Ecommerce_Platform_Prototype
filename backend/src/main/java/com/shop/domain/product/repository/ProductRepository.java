package com.shop.domain.product.repository;

import com.shop.domain.product.entity.Product;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 상품 레포지토리. 목록 검색(search)은 ProductRepositoryImpl에서 QueryDSL로 구현한다. */
public interface ProductRepository extends JpaRepository<Product, Long>, ProductRepositoryCustom {

    @Query("select p from Product p join fetch p.category where p.id = :productId")
    Optional<Product> findWithCategoryById(@Param("productId") Long productId);
}
