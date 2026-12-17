package com.shop.domain.review;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.review.exception.ReviewErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * 리뷰 에러 코드가 통합 설계서 8장과 같은지 확인.
 * REVIEW_003은 구매 확정 확인(백엔드C 연동 전 TODO)에서 쓰일 예정이라 API로는 아직 확인할 수 없다.
 */
class ReviewErrorCodeTest {

    @Test
    @DisplayName("REVIEW_001 404 · 002 409 · 003 400(구매 확정 전) · 004 403 · 005 404(리뷰 사진 없음)")
    void codesMatchDesign() {
        assertCode(ReviewErrorCode.REVIEW_NOT_FOUND, HttpStatus.NOT_FOUND, "REVIEW_001");
        assertCode(ReviewErrorCode.DUPLICATE_REVIEW, HttpStatus.CONFLICT, "REVIEW_002");
        assertCode(ReviewErrorCode.NOT_PURCHASE_CONFIRMED, HttpStatus.BAD_REQUEST, "REVIEW_003");
        assertCode(ReviewErrorCode.NOT_REVIEW_WRITER, HttpStatus.FORBIDDEN, "REVIEW_004");
        assertCode(ReviewErrorCode.REVIEW_IMAGE_NOT_FOUND, HttpStatus.NOT_FOUND, "REVIEW_005");
    }

    private void assertCode(ReviewErrorCode errorCode, HttpStatus status, String code) {
        assertThat(errorCode.getStatus()).as(code).isEqualTo(status);
        assertThat(errorCode.getCode()).isEqualTo(code);
    }
}
