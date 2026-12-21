package com.shop.domain.product.service;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.service.CategoryService;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.product.dto.ProductCreateRequest;
import com.shop.domain.product.dto.OriginCountryResponse;
import com.shop.domain.product.dto.ProductDetailResponse;
import com.shop.domain.product.dto.ProductGroupBuySummary;
import com.shop.domain.product.dto.ProductListResponse;
import com.shop.domain.product.dto.ProductSearchCondition;
import com.shop.domain.product.dto.ProductUpdateRequest;
import com.shop.domain.product.dto.RatingCountResponse;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.review.repository.ReviewRepository;
import com.shop.global.exception.CustomException;
import com.shop.global.response.PageResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
    private final GroupBuyRepository groupBuyRepository;
    private final ReviewRepository reviewRepository;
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
     * 상품 엔티티를 잠금 조회한다 (트랜잭션 안에서만). 트랜잭션이 끝날 때까지 같은 상품의 잠금 조회는 기다린다.
     * 예: 공동구매 등록의 OPEN 중복 확인. 없으면 PRODUCT_001
     */
    public Product findProductForUpdate(Long productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_NOT_FOUND));
    }

    /**
     * 원산지 목록 (상품 목록 원산지 필터용). 상품의 대표 공동구매 원산지별 상품 수를 주고,
     * 앞뒤 공백·대소문자만 다른 값은 합친다. 이름 가나다순. 상품 수는 ?country={name} 검색의 totalElements와 같다
     */
    public List<OriginCountryResponse> getOriginCountries() {
        return OriginCountryMerger.merge(productRepository.countProductsByOriginCountry());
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

    /** 상품 등록 (관리자). 반환값은 productId. 없는 카테고리면 CATEGORY_001 */
    @Transactional
    public Long createProduct(ProductCreateRequest request) {
        Category category = categoryService.findCategory(request.categoryId());
        Product product = Product.create(category, request.name(), request.description(),
                request.thumbnailUrl(), request.itemCondition());
        return productRepository.save(product).getId();
    }

    /**
     * 외부 상품에서 가져와 등록 (관리자, ExternalProductImportService가 호출). 반환값은 productId.
     * request.thumbnailUrl은 쓰지 않는다(외부 이미지는 저장하지 않음). 없는 카테고리면 CATEGORY_001.
     * 같은 (externalSource, externalId)가 이미 있으면 유니크 제약 위반(DataIntegrityViolationException)이 난다.
     * mediaInfo는 공동구매 가격 계산용 형식 정보 (null이면 비워 둔다 = 그 외 형식 1장).
     */
    @Transactional
    public Long createExternalProduct(ProductCreateRequest request, String externalSource, String externalId,
                                      String externalUrl, MediaInfo mediaInfo) {
        Category category = categoryService.findCategory(request.categoryId());
        Product product = Product.createExternal(category, request.name(), request.description(),
                request.itemCondition(), externalSource, externalId, externalUrl, mediaInfo);
        return productRepository.saveAndFlush(product).getId();
    }

    /**
     * 가격 계산용 형식 정보 갱신 (외부 상품 갱신 스케줄러가 외부 상세를 다시 읽을 때 부른다).
     * 바뀌었으면 true. 없는 상품이면 PRODUCT_001.
     */
    @Transactional
    public boolean updateMediaInfo(Long productId, MediaInfo mediaInfo) {
        return findProduct(productId).changeMediaInfo(mediaInfo);
    }

    /** 상품 수정 (관리자). 보낸 값만 바꾸고 수정된 상세를 돌려준다. 없으면 PRODUCT_001, 없는 카테고리면 CATEGORY_001 */
    @Transactional
    public ProductDetailResponse updateProduct(Long productId, ProductUpdateRequest request) {
        Product product = productRepository.findWithCategoryById(productId)
                .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_NOT_FOUND));
        Category category = request.categoryId() == null ? null : categoryService.findCategory(request.categoryId());
        product.update(category, request.name(), request.description(), request.thumbnailUrl(),
                request.itemCondition());
        if (request.discontinued() != null) {
            product.changeDiscontinued(request.discontinued());
        }
        productRepository.flush(); // updated_at을 반영한 뒤 응답을 만든다
        return toDetail(product);
    }

    /** 상품 상세 */
    public ProductDetailResponse getProduct(Long productId) {
        Product product = productRepository.findWithCategoryById(productId)
                .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_NOT_FOUND));
        return toDetail(product);
    }

    /** 상세 응답: 이미지(순서대로) + 대표 공동구매(가장 최근 1건, 없으면 null) + 평점 분포(5칸) */
    private ProductDetailResponse toDetail(Product product) {
        ProductGroupBuySummary groupBuy = groupBuyRepository.findFirstByProductIdOrderByIdDesc(product.getId())
                .map(g -> ProductGroupBuySummary.of(g, LocalDate.now(clock)))
                .orElse(null);
        Map<Integer, Long> countByRating = reviewRepository.countByRating(product.getId()).stream()
                .collect(Collectors.toMap(row -> ((Number) row[0]).intValue(), row -> ((Number) row[1]).longValue()));
        return ProductDetailResponse.of(product,
                productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId()), groupBuy,
                RatingCountResponse.distribution(countByRating));
    }
}
