package com.shop.domain.product.service;

import com.shop.domain.category.service.CategoryService;
import com.shop.domain.product.dto.ProductDetailResponse;
import com.shop.domain.product.dto.ProductListResponse;
import com.shop.domain.product.dto.ProductSearchCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryService categoryService;
    private final ProductImageRepository productImageRepository;
    private final Clock clock;

    /**
     * 상품 엔티티 조회 (다른 도메인에서도 사용).
     * 예: {@code Product product = productService.findProduct(productId);}
     * 없으면 PRODUCT_001
     */
    public Product findProduct(Long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_NOT_FOUND));
    }

    /**
     * 상품 목록 검색 (조건이 null이면 적용하지 않음). 카드에 대표 공동구매(가장 최근 1건) 요약을 붙인다.
     * 없는 categoryId면 CATEGORY_001
     */
    public PageResponse<ProductListResponse> getProducts(ProductSearchCondition condition, Pageable pageable) {
        if (condition.categoryId() != null) {
            categoryService.findCategory(condition.categoryId());
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        return PageResponse.from(
                productRepository.search(condition, now, pageable).map(row -> ProductListResponse.of(row, today)));
    }

    /** 상품 상세 */
    public ProductDetailResponse getProduct(Long productId) {
        Product product = productRepository.findWithCategoryById(productId)
                .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_NOT_FOUND));
        return ProductDetailResponse.of(product,
                productImageRepository.findByProductIdOrderBySortOrderAsc(productId));
    }
}
