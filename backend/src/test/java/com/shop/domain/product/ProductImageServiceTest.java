package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shop.domain.category.entity.Category;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.dto.ProductImageResponse;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.entity.ProductImage;
import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.service.ProductImageService;
import com.shop.domain.product.service.ProductService;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.file.FileStorageService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

/** 이미지 저장 뒤 실패하면 저장한 파일을 지운다 (고아 파일 방지) */
class ProductImageServiceTest {

    ProductService productService = mock(ProductService.class);
    ProductImageRepository productImageRepository = mock(ProductImageRepository.class);
    FileStorageService fileStorageService = mock(FileStorageService.class);
    ProductImageService productImageService =
            new ProductImageService(productService, productImageRepository, fileStorageService);

    List<MultipartFile> files = List.of(
            new MockMultipartFile("files", "a.jpg", "image/jpeg", ProductImageUploadIntegrationTest.jpg(10)),
            new MockMultipartFile("files", "b.png", "image/png", ProductImageUploadIntegrationTest.png(10)));

    @BeforeEach
    void setUp() {
        Product product = Product.create(Category.create("피규어"), "피규어", null, null, ItemCondition.NEW);
        given(productService.findProductForUpdate(1L)).willReturn(product);
        given(productImageRepository.findMaxSortOrder(anyLong())).willReturn(0);
    }

    @Test
    @DisplayName("1. DB 저장이 실패하면 저장했던 파일을 모두 지우고 예외를 그대로 던진다")
    void deleteFilesWhenDbFails() {
        given(fileStorageService.store(any(), eq("products/1"), eq("jpg"))).willReturn("/uploads/products/1/a.jpg");
        given(fileStorageService.store(any(), eq("products/1"), eq("png"))).willReturn("/uploads/products/1/b.png");
        given(productImageRepository.saveAllAndFlush(anyList())).willThrow(new DataIntegrityViolationException("db"));

        assertThatThrownBy(() -> productImageService.uploadImages(1L, files))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(fileStorageService).delete("/uploads/products/1/a.jpg");
        verify(fileStorageService).delete("/uploads/products/1/b.png");
    }

    @Test
    @DisplayName("2. 두 번째 파일 저장이 실패하면 첫 번째 파일을 지우고 DB에는 저장하지 않는다")
    void deleteFilesWhenStoreFails() {
        given(fileStorageService.store(any(), eq("products/1"), eq("jpg"))).willReturn("/uploads/products/1/a.jpg");
        given(fileStorageService.store(any(), eq("products/1"), eq("png")))
                .willThrow(new UncheckedIOException(new IOException("disk full")));

        assertThatThrownBy(() -> productImageService.uploadImages(1L, files))
                .isInstanceOf(UncheckedIOException.class);

        verify(fileStorageService).delete("/uploads/products/1/a.jpg");
        verify(productImageRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    @DisplayName("3. 파일 정리까지 실패해도 원래 예외를 던지고, 정리 실패는 suppressed로 남긴다")
    void cleanupFailureIsSuppressed() {
        given(fileStorageService.store(any(), any(), any())).willReturn("/uploads/products/1/x.jpg");
        given(productImageRepository.saveAllAndFlush(anyList())).willThrow(new DataIntegrityViolationException("db"));
        doThrow(new IllegalStateException("cleanup")).when(fileStorageService).delete(any());

        assertThatThrownBy(() -> productImageService.uploadImages(1L, files))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(2));
    }

    @Test
    @DisplayName("4. 이미지 삭제: 파일 삭제가 실패해도 예외 없이 DB 삭제·썸네일 교체를 마친다 (트랜잭션 밖이면 바로 지움)")
    void deleteImageFileFailureIsOnlyLogged() {
        Product product = productService.findProductForUpdate(1L);
        product.assignThumbnailIfEmpty("/uploads/products/1/a.jpg");
        ProductImage first = ProductImage.create(product, "/uploads/products/1/a.jpg", 1);
        ProductImage second = ProductImage.create(product, "/uploads/products/1/b.jpg", 2);
        given(productImageRepository.findByIdAndProductId(10L, 1L)).willReturn(Optional.of(first));
        given(productImageRepository.findByProductIdOrderBySortOrderAsc(1L)).willReturn(List.of(second));
        doThrow(new IllegalStateException("storage down")).when(fileStorageService).delete("/uploads/products/1/a.jpg");

        assertThat(productImageService.deleteImage(1L, 10L)).extracting(ProductImageResponse::imageUrl)
                .containsExactly("/uploads/products/1/b.jpg");

        verify(productImageRepository).delete(first);
        verify(fileStorageService).delete("/uploads/products/1/a.jpg");
        assertThat(product.getThumbnailUrl()).isEqualTo("/uploads/products/1/b.jpg");
    }

    @Test
    @DisplayName("5. 이미지 삭제: 이 상품의 이미지가 아니면 PRODUCT_004, DB·파일 모두 안 지움")
    void deleteImageNotFound() {
        given(productImageRepository.findByIdAndProductId(10L, 1L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> productImageService.deleteImage(1L, 10L))
                .isInstanceOf(CustomException.class)
                .extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(ProductErrorCode.PRODUCT_IMAGE_NOT_FOUND);
        verify(productImageRepository, never()).delete(any());
        verify(fileStorageService, never()).delete(any());
    }

    @Test
    @DisplayName("6. 순서 변경: 받은 순서대로 sortOrder 1..n, 썸네일(이 상품 사진)은 새 첫 사진으로")
    void reorderRenumbersAndMovesThumbnail() {
        Product product = productService.findProductForUpdate(1L);
        product.assignThumbnailIfEmpty("/uploads/products/1/a.jpg");
        List<ProductImage> images = threeImages(product);
        given(productImageRepository.findByProductIdOrderBySortOrderAsc(1L)).willReturn(images);

        List<ProductImageResponse> result = productImageService.reorderImages(1L, List.of(30L, 10L, 20L));

        assertThat(result).extracting(ProductImageResponse::imageId).containsExactly(30L, 10L, 20L);
        assertThat(result).extracting(ProductImageResponse::sortOrder).containsExactly(1, 2, 3);
        assertThat(images).extracting(ProductImage::getSortOrder).containsExactly(2, 3, 1);
        assertThat(product.getThumbnailUrl()).isEqualTo("/uploads/products/1/c.jpg");
    }

    @Test
    @DisplayName("7. 순서 변경 검사 순서: 빈 목록·null COMMON_001 → 중복 PRODUCT_005 → 남의 id PRODUCT_004 → 빠진 id PRODUCT_006")
    void reorderValidationOrder() {
        Product product = productService.findProductForUpdate(1L);
        List<ProductImage> images = threeImages(product);
        given(productImageRepository.findByProductIdOrderBySortOrderAsc(1L)).willReturn(images);

        assertErrorCode(() -> productImageService.reorderImages(1L, null), CommonErrorCode.INVALID_INPUT);
        assertErrorCode(() -> productImageService.reorderImages(1L, List.of()), CommonErrorCode.INVALID_INPUT);
        assertErrorCode(() -> productImageService.reorderImages(1L, Arrays.asList(10L, null)),
                CommonErrorCode.INVALID_INPUT);
        // 중복이면서 개수도 모자라도 중복이 먼저
        assertErrorCode(() -> productImageService.reorderImages(1L, List.of(10L, 10L)),
                ProductErrorCode.PRODUCT_IMAGE_ORDER_DUPLICATED);
        // 남의 id가 섞이고 개수도 모자라면 PRODUCT_004 (409로 잘못 안내하지 않음)
        assertErrorCode(() -> productImageService.reorderImages(1L, List.of(10L, 99L)),
                ProductErrorCode.PRODUCT_IMAGE_NOT_FOUND);
        assertErrorCode(() -> productImageService.reorderImages(1L, List.of(10L, 20L)),
                ProductErrorCode.PRODUCT_IMAGE_ORDER_MISMATCH);

        assertThat(images).extracting(ProductImage::getSortOrder).as("실패하면 순서를 바꾸지 않는다")
                .containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("8. 순서 변경: 썸네일이 사진에 없는 외부 주소면 그대로, 비어 있으면 새 첫 사진")
    void reorderThumbnailRule() {
        Product product = productService.findProductForUpdate(1L);
        given(productImageRepository.findByProductIdOrderBySortOrderAsc(1L)).willReturn(threeImages(product));

        productImageService.reorderImages(1L, List.of(20L, 10L, 30L));
        assertThat(product.getThumbnailUrl()).as("비어 있으면 새 첫 사진").isEqualTo("/uploads/products/1/b.jpg");

        product.update(null, null, null, "https://example.com/cover.jpg", null);
        productImageService.reorderImages(1L, List.of(30L, 10L, 20L));
        assertThat(product.getThumbnailUrl()).as("외부 주소는 그대로").isEqualTo("https://example.com/cover.jpg");
    }

    /** id 10·20·30, sortOrder 1·2·3, 주소 a·b·c */
    private static List<ProductImage> threeImages(Product product) {
        List<ProductImage> images = List.of(
                ProductImage.create(product, "/uploads/products/1/a.jpg", 1),
                ProductImage.create(product, "/uploads/products/1/b.jpg", 2),
                ProductImage.create(product, "/uploads/products/1/c.jpg", 3));
        for (int i = 0; i < images.size(); i++) {
            ReflectionTestUtils.setField(images.get(i), "id", (i + 1) * 10L);
        }
        return images;
    }

    private static void assertErrorCode(ThrowingCallable call, Object code) {
        assertThatThrownBy(call)
                .isInstanceOf(CustomException.class)
                .extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(code);
    }
}
