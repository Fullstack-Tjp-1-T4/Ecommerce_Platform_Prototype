package com.shop.domain.product.service;

import com.shop.domain.product.dto.ProductImageResponse;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.entity.ProductImage;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.support.ImageFileValidator;
import com.shop.domain.product.support.ImageFileValidator.ImageType;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.file.FileStorageService;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 상품 이미지 업로드 (관리자, R-04).
 * 1) 전부 검사 → 2) 저장 → 3) DB 저장. 하나라도 틀리면 아무것도 저장하지 않고,
 * 저장 뒤 DB 저장이 실패하면 저장한 파일을 지운다. 저장 위치는 FileStorageService가 정한다 (로컬 → 배포 때 S3).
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
        Product product = productService.findProduct(productId);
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
