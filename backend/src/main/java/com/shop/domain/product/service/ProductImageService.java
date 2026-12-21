package com.shop.domain.product.service;

import com.shop.domain.product.dto.ProductImageResponse;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.entity.ProductImage;
import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.support.ImageFileValidator;
import com.shop.domain.product.support.ImageFileValidator.ImageType;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.file.FileStorageService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 상품 이미지 업로드·삭제·순서 변경 (관리자, R-04).
 * 업로드: 1) 전부 검사 → 2) 저장 → 3) DB 저장. 하나라도 틀리면 아무것도 저장하지 않고,
 * 저장 뒤 DB 저장이 실패하면 저장한 파일을 지운다. 저장 위치는 FileStorageService가 정한다 (로컬 → 배포 때 S3).
 * 삭제: DB 기록을 지우고(썸네일이면 남은 첫 이미지로 교체), 커밋된 뒤에 실제 파일을 지운다.
 * 순서 변경: 사진 전체의 새 순서를 받아 sortOrder를 1부터 다시 매기고, 썸네일을 새 첫 사진으로 맞춘다.
 * 같은 상품의 이미지 작업(업로드·삭제·순서 변경)은 상품 행을 잠가(findProductForUpdate) 한 번에 하나씩 처리한다.
 * 잠그지 않으면 같은 이미지를 동시에 지울 때 뒤 요청이 이미 지워진 행을 지우려다 500이 난다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductImageService {

    /** 한 번에 올릴 수 있는 최대 이미지 수 (application.yml max-request-size 55MB = 5MB × 10장 + 구분자 여유분) */
    static final int MAX_FILES_PER_REQUEST = 10;

    private final ProductService productService;
    private final ProductImageRepository productImageRepository;
    private final FileStorageService fileStorageService;

    /**
     * 이미지를 기존 이미지 뒤에 순서대로 붙이고, 추가된 이미지 목록을 돌려준다.
     * 상품에 썸네일이 없으면 이번 첫 이미지를 썸네일로 지정한다.
     * 없는 상품 PRODUCT_001, 파일 없음·10개 초과·빈 파일 COMMON_001, 형식 PRODUCT_002, 크기 PRODUCT_003
     */
    @Transactional
    public List<ProductImageResponse> uploadImages(Long productId, List<MultipartFile> files) {
        Product product = productService.findProductForUpdate(productId);
        List<ImageType> types = validate(files);

        List<String> storedUrls = new ArrayList<>();
        try {
            String directory = "products/" + productId;
            for (int i = 0; i < files.size(); i++) {
                storedUrls.add(fileStorageService.store(files.get(i), directory, types.get(i).extension()));
            }
            int nextSortOrder = productImageRepository.findMaxSortOrder(productId) + 1;
            List<ProductImage> images = new ArrayList<>();
            for (int i = 0; i < storedUrls.size(); i++) {
                images.add(ProductImage.create(product, storedUrls.get(i), nextSortOrder + i));
            }
            productImageRepository.saveAllAndFlush(images);
            product.assignThumbnailIfEmpty(storedUrls.get(0));
            return images.stream().map(ProductImageResponse::from).toList();
        } catch (RuntimeException e) {
            storedUrls.forEach(url -> deleteQuietly(url, e));
            throw e;
        }
    }

    /**
     * 이미지 한 장을 지우고, 남은 이미지 목록(순서대로)을 돌려준다.
     * - 지운 이미지가 썸네일이면 남은 이미지 중 첫 번째(sort_order가 가장 작은 것)로 바꾸고, 남은 게 없으면 null.
     * - 실제 파일은 DB 커밋 뒤에 지운다 (DB 삭제가 롤백되면 파일은 남는다). 파일 삭제가 실패해도 DB 삭제는 그대로 두고 경고 로그만 남긴다.
     * - 남은 이미지의 순서 번호는 바꾸지 않는다. 모두 지우면 다음 업로드는 1번부터 붙는다.
     * 없는 상품 PRODUCT_001, 없는 이미지·다른 상품의 이미지 PRODUCT_004
     */
    @Transactional
    public List<ProductImageResponse> deleteImage(Long productId, Long imageId) {
        Product product = productService.findProductForUpdate(productId);
        ProductImage image = productImageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_IMAGE_NOT_FOUND));

        String deletedUrl = image.getImageUrl();
        productImageRepository.delete(image);
        productImageRepository.flush();

        List<ProductImage> remaining = productImageRepository.findByProductIdOrderBySortOrderAsc(productId);
        product.replaceThumbnailIfDeleted(deletedUrl, remaining.isEmpty() ? null : remaining.get(0).getImageUrl());
        deleteFileAfterCommit(deletedUrl);
        return remaining.stream().map(ProductImageResponse::from).toList();
    }

    /**
     * 이 상품의 사진 전체를 받은 순서대로 다시 매기고(sortOrder 1..n), 새 순서의 사진 목록을 돌려준다.
     * - 썸네일이 비었거나 이 상품의 사진 중 하나면 새 첫 사진으로 바꾼다 (사진 목록에 없는 외부 주소면 그대로).
     * - 두 관리자가 동시에 바꾸면 상품 잠금으로 차례대로 처리되고, 나중 요청의 순서가 남는다.
     * 검사 순서: 없는 상품 PRODUCT_001 → 빈 목록·null COMMON_001 → 중복 PRODUCT_005
     *   → 없는 이미지·다른 상품의 이미지 PRODUCT_004 → 빠진 이미지 PRODUCT_006 (409, 화면이 오래됨).
     *   다른 상품의 id가 섞이면 개수가 맞지 않아도 PRODUCT_006이 아니라 PRODUCT_004로 답한다.
     */
    @Transactional
    public List<ProductImageResponse> reorderImages(Long productId, List<Long> imageIds) {
        Product product = productService.findProductForUpdate(productId);
        if (imageIds == null || imageIds.isEmpty() || imageIds.stream().anyMatch(Objects::isNull)) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT, "imageIds: 사진 순서를 1개 이상 보내 주세요.");
        }
        if (new HashSet<>(imageIds).size() != imageIds.size()) {
            throw new CustomException(ProductErrorCode.PRODUCT_IMAGE_ORDER_DUPLICATED);
        }

        List<ProductImage> current = productImageRepository.findByProductIdOrderBySortOrderAsc(productId);
        Map<Long, ProductImage> byId = current.stream()
                .collect(Collectors.toMap(ProductImage::getId, Function.identity()));
        if (!byId.keySet().containsAll(imageIds)) {
            throw new CustomException(ProductErrorCode.PRODUCT_IMAGE_NOT_FOUND);
        }
        if (imageIds.size() != current.size()) {
            throw new CustomException(ProductErrorCode.PRODUCT_IMAGE_ORDER_MISMATCH);
        }

        List<ProductImage> ordered = imageIds.stream().map(byId::get).toList();
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).changeSortOrder(i + 1);
        }
        product.replaceThumbnailOnReorder(current.stream().map(ProductImage::getImageUrl).toList(),
                ordered.get(0).getImageUrl());
        return ordered.stream().map(ProductImageResponse::from).toList();
    }

    /** 트랜잭션 안이면 커밋된 뒤에, 아니면 바로 지운다 */
    private void deleteFileAfterCommit(String url) {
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
            log.warn("[ProductImageService] 이미지 기록은 지웠지만 파일 삭제 실패 (파일만 남음): {}", url, e);
        }
    }

    /** 저장 전에 전부 검사한다. 파일마다 형식을 돌려준다 */
    private List<ImageType> validate(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT, "files: 이미지 파일을 1개 이상 올려 주세요.");
        }
        if (files.size() > MAX_FILES_PER_REQUEST) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT,
                    "files: 이미지는 한 번에 " + MAX_FILES_PER_REQUEST + "개까지 올릴 수 있습니다.");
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
            log.warn("[ProductImageService] 업로드 실패 후 파일 정리 실패: {}", url, deleteFailure);
            cause.addSuppressed(deleteFailure);
        }
    }
}
