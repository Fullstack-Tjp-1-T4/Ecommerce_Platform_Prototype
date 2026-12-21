package com.shop.domain.review.repository;

import com.shop.domain.review.entity.Review;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByOrderItemId(Long orderItemId);

    /** 잠그고 조회 (리뷰 사진 업로드: 동시에 올려도 리뷰당 최대 장수를 넘지 않게 개수 확인 전에 잠근다) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Review r where r.id = :reviewId")
    Optional<Review> findByIdForUpdate(@Param("reviewId") Long reviewId);

    /** 상품별 리뷰 목록 (작성자 닉네임을 위해 회원을 함께 가져온다) */
    @Query(value = "select r from Review r join fetch r.member where r.product.id = :productId",
            countQuery = "select count(r) from Review r where r.product.id = :productId")
    Page<Review> findAllByProductIdWithMember(@Param("productId") Long productId, Pageable pageable);

    /**
     * 회원별 리뷰 목록 (상품명·썸네일을 위해 상품을 함께 가져온다: 목록 1번 + 개수 1번, 상품 추가 조회 없음).
     * 회원은 조인하지 않는다 (r.member.id는 review.member_id 컬럼만 씀).
     */
    @Query(value = "select r from Review r join fetch r.product where r.member.id = :memberId",
            countQuery = "select count(r) from Review r where r.member.id = :memberId")
    Page<Review> findAllByMemberIdWithProduct(@Param("memberId") Long memberId, Pageable pageable);

    /** 상품 평균 평점 (리뷰가 없으면 0) */
    @Query("select coalesce(avg(r.rating), 0) from Review r where r.product.id = :productId")
    Double findAverageRatingByProductId(@Param("productId") Long productId);

    long countByProductId(Long productId);

    /** 상품의 점수별 리뷰 수 (평점 분포용). 각 행은 [rating(Integer), count(Long)], 리뷰가 없는 점수는 행이 없다 */
    @Query("select r.rating, count(r) from Review r where r.product.id = :productId group by r.rating")
    List<Object[]> countByRating(@Param("productId") Long productId);
}
