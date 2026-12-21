package com.shop.domain.review.service;

import com.shop.domain.review.dto.ReviewImageResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 관리자 리뷰 관리. 지금은 리뷰 사진 삭제만 있다.
 * 트랜잭션은 ReviewImageService가 맡고, 이 클래스는 트랜잭션 밖이라 삭제가 커밋된 뒤에만 기록 로그를 남긴다.
 * 로그에는 관리자 id, reviewId, imageId, 시각만 남긴다 (리뷰 작성자 정보·파일 경로는 남기지 않음).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminReviewService {

    private final ReviewImageService reviewImageService;
    private final Clock clock;

    /** 리뷰 글은 그대로 두고 사진 한 장만 지운다. 남은 사진 목록(순서대로)을 돌려준다. REVIEW_001 / REVIEW_005 */
    public List<ReviewImageResponse> deleteReviewImage(Long adminId, Long reviewId, Long imageId) {
        List<ReviewImageResponse> remaining = reviewImageService.deleteImageByAdmin(reviewId, imageId);
        log.info("[AdminReview] 관리자 리뷰 사진 삭제 adminId={}, reviewId={}, imageId={}, deletedAt={}",
                adminId, reviewId, imageId, LocalDateTime.now(clock));
        return remaining;
    }
}
