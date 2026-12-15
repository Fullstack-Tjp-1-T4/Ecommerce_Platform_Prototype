package com.shop.domain.external.autoimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.domain.category.dto.CategoryCreateRequest;
import com.shop.domain.category.dto.CategoryResponse;
import com.shop.domain.category.service.CategoryService;
import com.shop.domain.external.autoimport.AutoImportRunResult.Status;
import com.shop.domain.external.autoimport.AutoImportRunResult.StopReason;
import com.shop.domain.external.client.ExternalProductClient;
import com.shop.domain.external.client.PhysicalFormat;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.dto.ExternalProductImportResponse;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.dto.ExternalProductSummary;
import com.shop.domain.external.exception.ExternalProductAlreadyImportedException;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.domain.external.repository.ExternalProductLinkRepository;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.external.service.ExternalProductProperties;
import com.shop.domain.external.service.ExternalProductService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.dto.ProductImageResponse;
import com.shop.domain.product.service.ProductImageService;
import com.shop.global.exception.CustomException;
import com.shop.global.file.FileStorageService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 자동 등록 실행 흐름 단위 테스트. 외부 API는 가짜 클라이언트, 저장 서비스는 mock.
 * (실제 저장·트랜잭션·검증까지 묶은 확인은 ExternalAutoImportIntegrationTest)
 */
class ExternalAutoImportServiceTest {

    FakeClient client;
    ExternalProductLinkRepository linkRepository = mock(ExternalProductLinkRepository.class);
    ExternalProductImportService importService = mock(ExternalProductImportService.class);
    ProductImageService productImageService = mock(ProductImageService.class);
    CategoryService categoryService = mock(CategoryService.class);
    ExternalAutoImportRepository autoImportRepository = mock(ExternalAutoImportRepository.class);
    FileStorageService fileStorageService = mock(FileStorageService.class);
    CoverImageRenderer coverImageRenderer = mock(CoverImageRenderer.class);
    AtomicInteger nextId = new AtomicInteger(100);

    @BeforeEach
    void setUp() {
        client = new FakeClient();
        when(linkRepository.findProductIds(anyString(), any())).thenReturn(List.of());
        when(categoryService.getCategories()).thenReturn(List.of(new CategoryResponse(7L, "음반·미디어")));
        when(coverImageRenderer.render(any(), any(), any())).thenReturn(new byte[] {1});
        when(importService.importProduct(anyString(), any())).thenAnswer(inv -> new ExternalProductImportResponse(
                (long) nextId.incrementAndGet(), "name", "일본", "discogs", inv.getArgument(0)));
        when(productImageService.uploadImages(any(), anyList()))
                .thenReturn(List.of(new ProductImageResponse(1L, "/uploads/products/1/cover.png", 0)));
    }

    @Test
    @DisplayName("꺼져 있으면(enabled=false) 아무것도 하지 않는다: DB·외부 API·저장 서비스 모두 안 부른다")
    void disabledDoesNothing() {
        AutoImportRunResult result = service(properties(false, 15)).runOnce();

        assertThat(result.status()).isEqualTo(Status.DISABLED);
        assertThat(client.calls()).isZero();
        verifyNoInteractions(autoImportRepository, importService, productImageService, categoryService,
                coverImageRenderer);
    }

    @Test
    @DisplayName("저장할 수 = min(한 번 최대 5, 상한 40 - 자동 가져온 상품 수)")
    void neededCount() {
        ExternalAutoImportService service = service(properties(true, 15));

        assertThat(service.neededCount(0)).isEqualTo(5);
        assertThat(service.neededCount(30)).isEqualTo(5);
        assertThat(service.neededCount(38)).isEqualTo(2);
        assertThat(service.neededCount(40)).isZero();
        assertThat(service.neededCount(45)).isZero(); // 넘어도 음수 아님
    }

    @Test
    @DisplayName("한 번 실행에 최대 5개: 검색 결과가 20개여도 5개만 저장한다 (상품·커버·자동 표시 각 5번)")
    void maxFivePerRun() {
        givenTotal(0);
        client.searchResult = page(i -> "r" + i, 20);

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(result.status()).isEqualTo(Status.COMPLETED);
        assertThat(result.needed()).isEqualTo(5);
        assertThat(result.created()).isEqualTo(5);
        assertThat(result.stopReason()).isEqualTo(StopReason.NONE);
        verify(importService, times(5)).importProduct(anyString(), any());
        verify(productImageService, times(5)).uploadImages(any(), anyList());
        verify(autoImportRepository, times(5)).saveAndFlush(any());
        assertThat(client.searchCalls).isEqualTo(1);
        assertThat(client.detailCalls).isEqualTo(5);
    }

    @Test
    @DisplayName("전체 상한 40개: 38개 있으면 2개만, 40개면 외부 API를 부르지 않는다")
    void totalCap() {
        givenTotal(38);
        client.searchResult = page(i -> "r" + i, 20);
        assertThat(service(properties(true, 15)).runOnce().created()).isEqualTo(2);

        clearInvocations(categoryService);
        client = new FakeClient();
        givenTotal(40);
        AutoImportRunResult result = service(properties(true, 15)).runOnce();
        assertThat(result.status()).isEqualTo(Status.NOTHING_TO_DO);
        assertThat(client.calls()).isZero();
        verifyNoInteractions(categoryService);
    }

    @Test
    @DisplayName("외부 호출은 한 번 실행에 최대 15회 (상세가 계속 실패해도 15회에서 멈춤)")
    void callLimit() {
        givenTotal(0);
        client.searchFn = n -> page(i -> "r" + n + "-" + i, 4);
        client.detailFn = id -> {
            throw new CustomException(ExternalProductErrorCode.NOT_FOUND);
        };

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(client.calls()).isEqualTo(15);
        assertThat(result.discogsCalls()).isEqualTo(15);
        assertThat(result.created()).isZero();
        assertThat(result.stopReason()).isEqualTo(StopReason.CALL_LIMIT);
        assertThat(result.skipped()).containsEntry("EXTERNAL_001", 12);
    }

    @Test
    @DisplayName("검색에서 429가 오면 그 실행은 바로 멈춘다 (추가 호출 없음)")
    void stopsOnRateLimitInSearch() {
        givenTotal(0);
        client.searchFn = n -> {
            throw new CustomException(ExternalProductErrorCode.TOO_MANY_REQUESTS);
        };

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(result.stopReason()).isEqualTo(StopReason.RATE_LIMITED);
        assertThat(client.calls()).isEqualTo(1);
        verifyNoInteractions(importService);
    }

    @Test
    @DisplayName("상세에서 429가 오면 앞서 저장한 것은 두고 바로 멈춘다")
    void stopsOnRateLimitInDetail() {
        givenTotal(0);
        client.searchResult = page(i -> "r" + i, 10);
        client.detailFn = id -> {
            if (id.equals("r2")) {
                throw new CustomException(ExternalProductErrorCode.TOO_MANY_REQUESTS);
            }
            return detail(id);
        };

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(result.created()).isEqualTo(2);
        assertThat(result.stopReason()).isEqualTo(StopReason.RATE_LIMITED);
        assertThat(client.detailCalls).isEqualTo(3);
        assertThat(client.searchCalls).isEqualTo(1);
    }

    @Test
    @DisplayName("토큰이 없으면(EXTERNAL_004) 그 실행은 바로 멈춘다")
    void stopsWhenNotConfigured() {
        givenTotal(0);
        client.searchFn = n -> {
            throw new CustomException(ExternalProductErrorCode.NOT_CONFIGURED);
        };

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(result.stopReason()).isEqualTo(StopReason.NOT_CONFIGURED);
        assertThat(client.calls()).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 가져온 상품(imported)은 건너뛰고, 같은 실행에서 다시 나온 상품도 한 번만 시도한다")
    void skipsImported() {
        givenTotal(0);
        List<ExternalProductSummary> items = new ArrayList<>();
        items.add(summary("a")); // DB에 이미 있는 상품 (linkRepository가 productId 55를 돌려줌)
        items.add(summary("b"));
        items.add(summary("b"));
        client.searchResult = new ExternalProductSearchResult("discogs", items, 0, 20, 1, false, 0);
        when(linkRepository.findProductIds(anyString(), any()))
                .thenReturn(List.<Object[]>of(new Object[] {"a", 55L}));

        AutoImportRunResult result = service(properties(true, 3)).runOnce();

        assertThat(result.created()).isEqualTo(1);
        assertThat(result.skipped()).containsEntry("ALREADY_IMPORTED", 2)   // 검색 2회 × a
                .containsEntry("DUPLICATE_IN_RUN", 3);
        verify(importService, never()).importProduct(eq("a"), any());
        verify(importService, times(1)).importProduct(eq("b"), any());
    }

    @Test
    @DisplayName("동시에 다른 곳에서 먼저 가져갔으면(EXTERNAL_005) 건너뛰고 계속한다")
    void skipsWhenImportedConcurrently() {
        givenTotal(0);
        client.searchResult = page(i -> "r" + i, 10);
        when(importService.importProduct(eq("r0"), any())).thenThrow(new ExternalProductAlreadyImportedException(9L));

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(result.created()).isEqualTo(5);
        assertThat(result.skipped()).containsEntry("ALREADY_IMPORTED", 1);
    }

    @Test
    @DisplayName("한 상품이 실패해도(자동 표시 저장 실패) 다음 상품으로 넘어가고, 저장한 커버 파일은 지운다")
    void oneFailureDoesNotStopRun() {
        givenTotal(0);
        client.searchResult = page(i -> "r" + i, 10);
        AtomicInteger n = new AtomicInteger();
        when(autoImportRepository.saveAndFlush(any())).thenAnswer(inv -> {
            if (n.incrementAndGet() == 1) {
                throw new IllegalStateException("db down");
            }
            return inv.getArgument(0);
        });

        AutoImportRunResult result = service(properties(true, 15)).runOnce();

        assertThat(result.created()).isEqualTo(5);
        assertThat(result.skipped()).containsEntry("ERROR", 1);
        verify(fileStorageService, times(1)).delete("/uploads/products/1/cover.png");
    }

    @Test
    @DisplayName("가져오기 요청: 음반·미디어 카테고리, 상품 상태 NEW, 설명은 자동 작성(null). 커버는 cover.png, 자동 표시에 한글 원산지 저장")
    void importRequest() {
        givenTotal(39);
        client.searchResult = page(i -> "r" + i, 3);

        service(properties(true, 15)).runOnce();

        verify(importService).importProduct("r0",
                new ExternalProductImportRequest(7L, ItemCondition.NEW, null));
        verify(coverImageRenderer).render("Artist - r0", PhysicalFormat.VINYL, 1997);
        ArgumentCaptor<ExternalAutoImport> saved = ArgumentCaptor.forClass(ExternalAutoImport.class);
        verify(autoImportRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getProductId()).isEqualTo(101L);
        assertThat(saved.getValue().getExternalId()).isEqualTo("r0");
        assertThat(saved.getValue().getExternalSource()).isEqualTo("discogs");
        assertThat(saved.getValue().getOriginCountry()).isEqualTo("일본"); // 가져오기 응답의 한글 원산지
        verify(productImageService).uploadImages(eq(101L), argThat(files -> files.size() == 1
                && "cover.png".equals(files.get(0).getOriginalFilename())
                && "image/png".equals(files.get(0).getContentType())));
    }

    @Test
    @DisplayName("원산지 저장 값: 앞뒤 공백 제거, 비면 null, 50자 넘으면 50자까지")
    void originCountry() {
        assertThat(ExternalAutoImportService.originCountry(" 일본 ")).isEqualTo("일본");
        assertThat(ExternalAutoImportService.originCountry("Belgium")).isEqualTo("Belgium");
        assertThat(ExternalAutoImportService.originCountry(null)).isNull();
        assertThat(ExternalAutoImportService.originCountry("  ")).isNull();
        assertThat(ExternalAutoImportService.originCountry("가".repeat(60))).hasSize(50);
    }

    @Test
    @DisplayName("키워드·형식을 돌려 가며 검색한다 (4 키워드 × 3 형식)")
    void rotatesKeywordsAndFormats() {
        givenTotal(0);
        client.searchResult = new ExternalProductSearchResult("discogs", List.of(), 0, 20, 0, false, 0);

        service(properties(true, 15)).runOnce();

        assertThat(client.searches).hasSize(15);
        assertThat(client.searches.subList(0, 5)).containsExactly(
                "limited edition/Vinyl/0", "japan press/Vinyl/0", "anniversary edition/Vinyl/0",
                "colored vinyl/Vinyl/0", "limited edition/CD/0");
        assertThat(client.searches.get(12)).isEqualTo("limited edition/Vinyl/1");
    }

    @Test
    @DisplayName("음반·미디어 카테고리가 없으면 만들고, 있으면 그대로 쓴다")
    void ensuresCategory() {
        when(categoryService.getCategories()).thenReturn(List.of(new CategoryResponse(1L, "가전")));
        when(categoryService.createCategory(any())).thenReturn(9L);
        ExternalAutoImportService service = service(properties(true, 15));

        assertThat(service.ensureCategory()).isEqualTo(9L);
        verify(categoryService).createCategory(new CategoryCreateRequest("음반·미디어"));

        when(categoryService.getCategories()).thenReturn(List.of(new CategoryResponse(3L, "음반·미디어")));
        assertThat(service.ensureCategory()).isEqualTo(3L);
        verify(categoryService, times(1)).createCategory(any());
    }

    @Test
    @DisplayName("실행이 겹치면(앞 실행이 도는 중) 두 번째 실행은 바로 돌아온다")
    void preventsOverlappingRuns() {
        givenTotal(0);
        AtomicReference<ExternalAutoImportService> self = new AtomicReference<>();
        AtomicReference<AutoImportRunResult> nested = new AtomicReference<>();
        client.searchFn = n -> {
            nested.compareAndSet(null, self.get().runOnce()); // 실행 도중 다시 부름
            return page(i -> "r" + i, 10);
        };
        self.set(service(properties(true, 15)));

        AutoImportRunResult first = self.get().runOnce();

        assertThat(nested.get().status()).isEqualTo(Status.ALREADY_RUNNING);
        assertThat(first.created()).isEqualTo(5);
        assertThat(self.get().runOnce().status()).isEqualTo(Status.COMPLETED); // 끝난 뒤에는 다시 돈다
    }

    // ---- helpers ----

    private ExternalAutoImportProperties properties(boolean enabled, int maxCalls) {
        return new ExternalAutoImportProperties(enabled, Duration.ofMinutes(5), Duration.ofHours(6), null, null,
                5, 40, maxCalls, 5, "음반·미디어");
    }

    private ExternalAutoImportService service(ExternalAutoImportProperties props) {
        ExternalProductService externalProductService = new ExternalProductService(List.of(client),
                new ExternalProductProperties("discogs", Duration.ofMinutes(10), 500), linkRepository, java.time.Clock.systemUTC());
        return new ExternalAutoImportService(props, externalProductService, importService, productImageService,
                categoryService, autoImportRepository, fileStorageService, coverImageRenderer,
                mock(PlatformTransactionManager.class));
    }

    private void givenTotal(long total) {
        when(autoImportRepository.count()).thenReturn(total);
    }

    private static ExternalProductSearchResult page(Function<Integer, String> id, int size) {
        return new ExternalProductSearchResult("discogs",
                IntStream.range(0, size).mapToObj(i -> summary(id.apply(i))).toList(), 0, 20, 5, true, 0);
    }

    private static ExternalProductSummary summary(String id) {
        return ExternalProductSummary.of(id, "Artist - " + id, "https://img", "Japan", "일본", "Vinyl, LP");
    }

    private static ExternalProductDetail detail(String id) {
        return new ExternalProductDetail("discogs", id, "Artist - " + id, "https://img", List.of(), "Japan", "일본",
                "Vinyl, LP", null, null, null, 1997, List.of("Label"), "https://www.discogs.com/release/" + id,
                false, null);
    }

    /** 호출 수를 세는 가짜 Discogs 클라이언트 */
    static class FakeClient implements ExternalProductClient {
        int searchCalls;
        int detailCalls;
        final List<String> searches = new ArrayList<>();
        ExternalProductSearchResult searchResult;
        Function<Integer, ExternalProductSearchResult> searchFn;
        Function<String, ExternalProductDetail> detailFn = ExternalAutoImportServiceTest::detail;

        int calls() {
            return searchCalls + detailCalls;
        }

        @Override
        public String source() {
            return "discogs";
        }

        @Override
        public ExternalProductSearchResult search(String keyword, PhysicalFormat format, int page) {
            searchCalls++;
            searches.add(keyword + "/" + format.label() + "/" + page);
            return searchFn != null ? searchFn.apply(searchCalls) : searchResult;
        }

        @Override
        public ExternalProductDetail getDetail(String externalId) {
            detailCalls++;
            return detailFn.apply(externalId);
        }
    }
}
