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
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.service.ProductImageService;
import com.shop.domain.product.service.ProductService;
import com.shop.global.file.FileStorageService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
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
        given(productService.findProduct(1L)).willReturn(product);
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
}
