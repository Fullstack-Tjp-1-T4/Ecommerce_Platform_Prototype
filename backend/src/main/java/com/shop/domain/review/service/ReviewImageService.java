package com.shop.domain.review.service;

import com.shop.domain.product.support.ImageFileValidator;
import com.shop.domain.product.support.ImageFileValidator.ImageType;
import com.shop.domain.review.dto.ReviewImageResponse;
import com.shop.domain.review.entity.Review;
import com.shop.domain.review.entity.ReviewImage;
import com.shop.domain.review.exception.ReviewErrorCode;
import com.shop.domain.review.repository.ReviewImageRepository;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.file.FileStorageService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 리뷰 사진 업로드·삭제 (본인 리뷰만). 상품 이미지(ProductImageService)와 같은 규칙을 쓴다.
 * - 저장: FileStorageService로 reviews/{reviewId}/{UUID}.{확장자} → URL "/uploads/reviews/{reviewId}/…"
 * - 검사: ImageFileValidator (jpg·png·webp, 장당 5MB, 확장자·Content-Type·시그니처)
 * - 실제 파일은 DB 커밋 뒤에 지운다. 파일 삭제가 실패해도 DB 삭제는 그대로 두고 경고 로그만 남긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewImageService {

    /** 리뷰당 최대 사진 수 (이미 있는 사진 + 새 사진) */
    public static final int MAX_IMAGES_PER_REVIEW = 5;

    private final ReviewRepository reviewRepository;
    private final ReviewImageRepository reviewImageRepository;
    private final FileStorageService fileStorageService;

    /**
     * 사진을 기존 사진 뒤에 순서대로 붙이고, 그 리뷰의 사진 전체 목록(순서대로)을 돌려준다.
     * 리뷰 행을 잠근 뒤 개수를 세서, 동시에 올려도 합계가 5장을 넘지 않는다.
     * 없는 리뷰 REVIEW_001, 남의 리뷰 REVIEW_004, 파일 없음·빈 파일·5장 초과 COMMON_001, 형식 PRODUCT_002, 크기 PRODUCT_003
     */
    @Transactional
    public List<ReviewImageResponse> uploadImages(Long memberId, Long reviewId, List<MultipartFile> files) {
        Review review = reviewRepository.findByIdForUpdate(reviewId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.REVIEW_NOT_FOUND));
        checkWriter(review, memberId);
        List<ImageType> types = validate(files, reviewImageRepository.countByReviewId(reviewId));

        List<String> storedUrls = new ArrayList<>();
        try {
            String directory = "reviews/" + reviewId;
            for (int i = 0; i < files.size(); i++) {
                storedUrls.add(fileStorageService.store(files.get(i), directory, types.get(i).extension()));
            }
            int nextSortOrder = reviewImageRepository.findMaxSortOrder(reviewId) + 1;
            List<ReviewImage> images = new ArrayList<>();
            for (int i = 0; i < storedUrls.size(); i++) {
                images.add(ReviewImage.create(review, storedUrls.get(i), nextSortOrder + i));
            }
            reviewImageRepository.saveAllAndFlush(images);
        } catch (RuntimeException e) {
            storedUrls.forEach(url -> deleteQuietly(url, e));
            throw e;
        }
        return imagesOf(reviewId);
    }

    /**
     * 사진 한 장을 지우고, 남은 사진 목록(순서대로)을 돌려준다. 남은 사진의 순서 번호는 바꾸지 않는다.
     * 없는 리뷰 REVIEW_001, 남의 리뷰 REVIEW_004, 없는 사진·다른 리뷰의 사진 REVIEW_005
     */
    @Transactional
    public List<ReviewImageResponse> deleteImage(Long memberId, Long reviewId, Long imageId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.REVIEW_NOT_FOUND));
        checkWriter(review, memberId);
        return deleteImageOf(reviewId, imageId);
    }

    /**
     * 관리자 사진 삭제: 작성자 확인 없이 사진 한 장만 지우고(리뷰 글은 그대로), 남은 사진 목록(순서대로)을 돌려준다.
     * 처리는 본인 삭제와 같다 (행 삭제 → 커밋 뒤 파일 삭제, 남은 사진 순서 번호 유지).
     * 없는 리뷰 REVIEW_001, 없는 사진·다른 리뷰의 사진 REVIEW_005. 관리자 권한은 /api/admin/** 보안 규칙이 확인한다.
     */
    @Transactional
    public List<ReviewImageResponse> deleteImageByAdmin(Long reviewId, Long imageId) {
        if (!reviewRepository.existsById(reviewId)) {
            throw new CustomException(ReviewErrorCode.REVIEW_NOT_FOUND);
        }
        return deleteImageOf(reviewId, imageId);
    }

    /** 리뷰의 사진 한 장을 지운다: 행 삭제(flush) → 커밋 뒤 파일 삭제. 없는 사진·다른 리뷰의 사진 REVIEW_005 */
    private List<ReviewImageResponse> deleteImageOf(Long reviewId, Long imageId) {
        ReviewImage image = reviewImageRepository.findByIdAndReviewId(imageId, reviewId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.REVIEW_IMAGE_NOT_FOUND));

        reviewImageRepository.delete(image);
        reviewImageRepository.flush();
        deleteFileAfterCommit(image.getImageUrl());
        return imagesOf(reviewId);
    }

    /**
     * 리뷰를 지우기 전에 부른다: 그 리뷰의 사진 행을 모두 지우고(review_image → review FK 순서),
     * 실제 파일은 커밋 뒤에 지운다. 리뷰 삭제가 롤백되면 사진 행도 같이 롤백되고 파일도 남는다.
     */
    @Transactional
    public void deleteAllOfReview(Long reviewId) {
        List<ReviewImage> images = reviewImageRepository.findByReviewIdOrderBySortOrderAscIdAsc(reviewId);
        if (images.isEmpty()) {
            return;
        }
        // 일괄 삭제(deleteAllInBatch)는 영속성 컨텍스트에 남은 사진이 지워진 리뷰를 가리켜 flush가 실패하므로,
        // 엔티티로 지운다 (리뷰당 최대 5장이라 DELETE도 최대 5번). 지운 순서대로 사진 → 리뷰 순으로 실행된다.
        reviewImageRepository.deleteAll(images);
        images.forEach(image -> deleteFileAfterCommit(image.getImageUrl()));
    }

    /**
     * 리뷰 ID별 사진 목록(순서대로)을 쿼리 1번으로 구한다. 사진이 없는 리뷰는 맵에 없다 (호출하는 쪽에서 빈 목록으로).
     * 리뷰 ID가 없으면(빈 페이지) 쿼리를 보내지 않는다.
     */
    @Transactional(readOnly = true)
    public Map<Long, List<ReviewImageResponse>> getImages(Collection<Long> reviewIds) {
        if (reviewIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<ReviewImageResponse>> imagesByReview = new HashMap<>();
        for (ReviewImage image : reviewImageRepository.findAllByReviewIdIn(reviewIds)) {
            imagesByReview.computeIfAbsent(image.getReview().getId(), id -> new ArrayList<>())
                    .add(ReviewImageResponse.from(image));
        }
        return imagesByReview;
    }

    private List<ReviewImageResponse> imagesOf(Long reviewId) {
        return reviewImageRepository.findByReviewIdOrderBySortOrderAscIdAsc(reviewId).stream()
                .map(ReviewImageResponse::from)
                .toList();
    }

    private void checkWriter(Review review, Long memberId) {
        if (!review.isWrittenBy(memberId)) {
            throw new CustomException(ReviewErrorCode.NOT_REVIEW_WRITER);
        }
    }

    /** 트랜잭션 안이면 커밋된 뒤에, 아니면 바로 지운다 */
    void deleteFileAfterCommit(String url) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteFileOrWarn(url);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteFileOrWarn(url);
            }
        });
    }

    private void deleteFileOrWarn(String url) {
        try {
            fileStorageService.delete(url);
        } catch (RuntimeException e) {
            log.warn("[ReviewImageService] 사진 기록은 지웠지만 파일 삭제 실패 (파일만 남음): {}", url, e);
        }
    }

    /** 저장 전에 전부 검사한다. 파일마다 형식을 돌려준다 */
    private List<ImageType> validate(List<MultipartFile> files, long existingCount) {
        if (files == null || files.isEmpty()) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT, "files: 사진 파일을 1개 이상 올려 주세요.");
        }
        if (existingCount + files.size() > MAX_IMAGES_PER_REVIEW) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT,
                    "files: 리뷰 사진은 " + MAX_IMAGES_PER_REVIEW + "장까지 올릴 수 있습니다. (지금 " + existingCount + "장)");
        }
        List<ImageType> types = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            String field = "files[" + i + "]";
            if (files.get(i).isEmpty()) {
                throw new CustomException(CommonErrorCode.INVALID_INPUT, field + ": 빈 파일입니다.");
            }
            types.add(ImageFileValidator.validate(files.get(i), field));
        }
        return types;
    }

    private void deleteQuietly(String url, RuntimeException cause) {
        try {
            fileStorageService.delete(url);
        } catch (RuntimeException deleteFailure) {
            log.warn("[ReviewImageService] 업로드 실패 후 파일 정리 실패: {}", url, deleteFailure);
            cause.addSuppressed(deleteFailure);
        }
    }
}
