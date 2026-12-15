package com.shop.domain.external.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shop.domain.category.service.CategoryService;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.exception.ExternalProductAlreadyImportedException;
import com.shop.domain.external.repository.ExternalProductLinkRepository;
import com.shop.domain.product.service.ProductService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** 가져오기 서비스: 동시 가져오기 경합, 자동 설명, 이름 길이 제한 */
class ExternalProductImportServiceTest {

    private final ExternalProductService externalProductService = mock(ExternalProductService.class);
    private final ExternalProductLinkRepository linkRepository = mock(ExternalProductLinkRepository.class);
    private final ProductService productService = mock(ProductService.class);
    private final ExternalProductImportService service = new ExternalProductImportService(
            externalProductService, linkRepository, productService, mock(CategoryService.class),
            mock(com.shop.domain.external.refresh.ExternalProductSyncRepository.class), java.time.Clock.systemUTC());

    @Test
    @DisplayName("동시에 같은 상품을 가져와 유니크 제약에 걸리면, 먼저 저장된 productId로 409 EXTERNAL_005")
    void concurrentImportBecomesConflict() {
        when(externalProductService.currentSource()).thenReturn("discogs");
        when(externalProductService.getCachedDetail("7")).thenReturn(detail("A - B", List.of("L"), 2001));
        when(linkRepository.findProductId("discogs", "7")).thenReturn(Optional.empty(), Optional.of(42L));
        when(productService.createExternalProduct(any(), eq("discogs"), eq("7"), any(), any()))
                .thenThrow(new DataIntegrityViolationException("uk_product_external"));

        assertThatThrownBy(() -> service.importProduct("7", new ExternalProductImportRequest(1L, null, null)))
                .isInstanceOfSatisfying(ExternalProductAlreadyImportedException.class,
                        e -> assertThat(e.getProductId()).isEqualTo(42L));
    }

    @Test
    @DisplayName("자동 설명은 \"형식 / 레이블 / 연도\"이고 없는 칸은 뺀다. 이름은 100자로 자른다")
    void autoDescriptionAndTruncate() {
        assertThat(ExternalProductImportService.autoDescription(detail("n", List.of("L1", "L2"), 1997)))
                .isEqualTo("Vinyl, LP / L1, L2 / 1997");
        assertThat(ExternalProductImportService.autoDescription(detail("n", List.of(), null))).isEqualTo("Vinyl, LP");
        String longName = "가".repeat(150);
        String cut = ExternalProductImportService.truncate(longName, 100);
        assertThat(cut).hasSize(100).endsWith("…");
        assertThat(ExternalProductImportService.truncate("짧은 이름", 100)).isEqualTo("짧은 이름");
    }

    private static ExternalProductDetail detail(String name, List<String> labels, Integer year) {
        return new ExternalProductDetail("discogs", "7", name, "img", List.of("img"), "US", "미국", "Vinyl, LP",
                new BigDecimal("9.99"), 3, 230, year, labels, "https://www.discogs.com/release/7", false, null);
    }
}
