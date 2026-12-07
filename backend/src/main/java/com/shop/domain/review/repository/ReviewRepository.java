package com.shop.domain.review.repository;

import com.shop.domain.review.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByOrderItemId(Long orderItemId);

    /** 상품별 리뷰 목록 (작성자 닉네임을 위해 회원을 함께 가져온다) */
    @Query(value = "select r from Review r join fetch r.member where r.product.id = :productId",
            countQuery = "select count(r) from Review r where r.product.id = :productId")
    Page<Review> findAllByProductIdWithMember(@Param("productId") Long productId, Pageable pageable);

    /** 상품 평균 평점 (리뷰가 없으면 0) */
    @Query("select coalesce(avg(r.rating), 0) from Review r where r.product.id = :productId")
    Double findAverageRatingByProductId(@Param("productId") Long productId);

    long countByProductId(Long productId);
}
