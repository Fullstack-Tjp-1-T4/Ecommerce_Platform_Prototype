package com.shop.domain.review.repository;

import com.shop.domain.review.entity.ReviewImage;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewImageRepository extends JpaRepository<ReviewImage, Long> {

    List<ReviewImage> findByReviewIdOrderBySortOrderAscIdAsc(Long reviewId);

    /** 이 리뷰의 사진일 때만 찾는다 (다른 리뷰의 사진 id면 빈 값) */
    Optional<ReviewImage> findByIdAndReviewId(Long id, Long reviewId);

    long countByReviewId(Long reviewId);

    /** 리뷰 사진의 마지막 순서 번호 (사진이 없으면 0). 새 사진은 이 다음 번호부터 붙인다 */
    @Query("select coalesce(max(i.sortOrder), 0) from ReviewImage i where i.review.id = :reviewId")
    int findMaxSortOrder(@Param("reviewId") Long reviewId);

    /**
     * 여러 리뷰의 사진을 한 번에 (리뷰 목록 한 페이지에 쿼리 1번, N+1 방지). 리뷰별로 순서대로 정렬해 돌려준다.
     * i.review.id는 review_id 컬럼이라 리뷰 테이블을 조인하지 않는다.
     */
    @Query("select i from ReviewImage i where i.review.id in :reviewIds order by i.review.id, i.sortOrder, i.id")
    List<ReviewImage> findAllByReviewIdIn(@Param("reviewIds") Collection<Long> reviewIds);
}
