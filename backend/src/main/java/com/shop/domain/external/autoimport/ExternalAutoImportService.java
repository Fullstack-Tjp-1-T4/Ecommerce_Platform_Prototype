package com.shop.domain.external.autoimport;

import com.shop.domain.category.dto.CategoryCreateRequest;
import com.shop.domain.category.dto.CategoryResponse;
import com.shop.domain.category.service.CategoryService;
import com.shop.domain.external.autoimport.AutoImportRunResult.Status;
import com.shop.domain.external.autoimport.AutoImportRunResult.StopReason;
import com.shop.domain.external.client.PhysicalFormat;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.dto.ExternalProductImportResponse;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.dto.ExternalProductSummary;
import com.shop.domain.external.exception.ExternalProductAlreadyImportedException;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.external.service.ExternalProductService;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.service.ProductImageService;
import com.shop.global.exception.CustomException;
import com.shop.global.exception.ErrorCode;
import com.shop.global.file.FileStorageService;
import com.shop.global.response.PageResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 외부 상품 자동 가져오기: Discogs에서 상품을 골라 우리 상품으로 저장하고, 직접 그린 커버 이미지를 썸네일로 붙인다.
 * 공동구매는 열지 않는다 (백엔드B 담당. 자동 가져온 상품은 {@link #getAutoImportedProducts}·
 * {@link ExternalAutoImportRepository#findAllProductIds()}로 찾는다).
 * <p>
 * 한 번 실행 흐름
 * <ol>
 *   <li>새로 저장할 수 = min(한 번 최대 5, 전체 상한 40 - 자동 가져온 상품 수). 0이면 외부 API를 부르지 않는다.</li>
 *   <li>"음반·미디어" 카테고리(EXTERNAL_AUTO_IMPORT_CATEGORY)가 없으면 만든다.</li>
 *   <li>키워드·형식·페이지를 돌려 가며 검색 → 이미 가져온 것은 빼고 → 상품 하나씩 저장한다.</li>
 *   <li>상품 하나 = 외부 상세 읽기(트랜잭션 밖) → [ExternalProductImportService 가져오기 + ProductImageService 커버 업로드
 *       + 자동 표시]를 한 트랜잭션으로. 중간에 실패하면 그 상품만 통째로 되돌리고 다음 상품으로 넘어간다.</li>
 * </ol>
 * Discogs 호출은 한 번에 maxCallsPerRun(15)회까지. 429(EXTERNAL_002)나 토큰 오류(EXTERNAL_004)가 오면 그 실행은 바로 멈춘다.
 * 같은 서버에서 실행이 겹치지 않게 막고, 재시작으로 다시 돌아도 유니크 제약(uk_product_external)과 imported 표시로
 * 같은 외부 상품이 두 번 저장되지 않는다.
 * <p>
 * 약관(docs/external-product-guide.md): Discogs 이미지·가격은 쓰지 않는다. 이미지는 CoverImageRenderer로 직접 그린다.
 */
@Slf4j
@Service
public class ExternalAutoImportService {

    static final String COVER_FILENAME = "cover.png";
    static final String SKIP_ALREADY_IMPORTED = "ALREADY_IMPORTED";
    static final String SKIP_DUPLICATE_IN_RUN = "DUPLICATE_IN_RUN";
    static final String SKIP_ERROR = "ERROR";
    static final int MAX_ORIGIN_COUNTRY_LENGTH = 50;

    private final ExternalAutoImportProperties properties;
    private final ExternalProductService externalProductService;
    private final ExternalProductImportService importService;
    private final ProductImageService productImageService;
    private final CategoryService categoryService;
    private final ExternalAutoImportRepository autoImportRepository;
    private final FileStorageService fileStorageService;
    private final CoverImageRenderer coverImageRenderer;
    private final TransactionTemplate transactionTemplate;

    private final AtomicBoolean running = new AtomicBoolean(false);
    /** 키워드·형식·페이지 조합 순서 (실행마다 이어서 돈다. 서버를 다시 켜면 처음부터) */
    private final AtomicInteger cursor = new AtomicInteger();

    public ExternalAutoImportService(ExternalAutoImportProperties properties,
                                     ExternalProductService externalProductService,
                                     ExternalProductImportService importService,
                                     ProductImageService productImageService,
                                     CategoryService categoryService,
                                     ExternalAutoImportRepository autoImportRepository,
                                     FileStorageService fileStorageService,
                                     CoverImageRenderer coverImageRenderer,
                                     PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.externalProductService = externalProductService;
        this.importService = importService;
        this.productImageService = productImageService;
        this.categoryService = categoryService;
        this.autoImportRepository = autoImportRepository;
        this.fileStorageService = fileStorageService;
        this.coverImageRenderer = coverImageRenderer;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** 자동 가져온 상품 목록 (최근 것부터) */
    public PageResponse<AutoImportedProductResponse> getAutoImportedProducts(Pageable pageable) {
        return PageResponse.from(autoImportRepository.findAutoImportedProducts(pageable));
    }

    /** 한 번 실행. 꺼져 있으면 아무것도 하지 않고, 앞 실행이 도는 중이면 바로 돌아온다 */
    public AutoImportRunResult runOnce() {
        if (!properties.enabled()) {
            return AutoImportRunResult.of(Status.DISABLED);
        }
        if (!running.compareAndSet(false, true)) {
            log.warn("[외부 자동 가져오기] 앞 실행이 아직 끝나지 않아 이번 실행은 건너뜁니다.");
            return AutoImportRunResult.of(Status.ALREADY_RUNNING);
        }
        try {
            return run();
        } catch (RuntimeException e) {
            log.error("[외부 자동 가져오기] 실행 실패: {}", e.getClass().getSimpleName(), e);
            return AutoImportRunResult.of(Status.FAILED);
        } finally {
            running.set(false);
        }
    }

    private AutoImportRunResult run() {
        long total = autoImportRepository.count();
        int needed = neededCount(total);
        if (needed == 0) {
            log.info("[외부 자동 가져오기] 상한 도달: 자동 가져온 상품 {}개(상한 {}). 외부 API를 부르지 않습니다.",
                    total, properties.maxTotalProducts());
            return AutoImportRunResult.of(Status.NOTHING_TO_DO);
        }

        Run run = new Run(needed);
        String source;
        try {
            source = externalProductService.currentSource();
        } catch (CustomException e) {
            run.stopReason = StopReason.NOT_CONFIGURED;
            return finish(run, total);
        }
        Long categoryId = ensureCategory();

        searchLoop:
        while (run.created < needed) {
            if (run.calls >= properties.maxCallsPerRun()) {
                run.stopReason = StopReason.CALL_LIMIT;
                break;
            }
            Combo combo = nextCombo();
            run.calls++;
            run.searches++;
            ExternalProductSearchResult result;
            try {
                result = externalProductService.search(combo.keyword(), combo.format().label(), combo.page());
            } catch (CustomException e) {
                if (stopsRun(e, run)) {
                    break;
                }
                run.skip("SEARCH_" + e.getErrorCode().getCode());
                continue;
            }
            run.searchedItems += result.content().size();

            for (ExternalProductSummary item : result.content()) {
                if (run.created >= needed) {
                    break searchLoop;
                }
                if (item.imported()) {
                    run.skip(SKIP_ALREADY_IMPORTED);
                    continue;
                }
                if (!run.tried.add(item.externalId())) {
                    run.skip(SKIP_DUPLICATE_IN_RUN);
                    continue;
                }
                if (run.calls >= properties.maxCallsPerRun()) {
                    run.stopReason = StopReason.CALL_LIMIT;
                    break searchLoop;
                }
                run.calls++;
                try {
                    importOne(item.externalId(), combo.format(), categoryId, source);
                    run.created++;
                } catch (ExternalProductAlreadyImportedException e) {
                    run.skip(SKIP_ALREADY_IMPORTED);
                } catch (CustomException e) {
                    if (stopsRun(e, run)) {
                        break searchLoop;
                    }
                    log.warn("[외부 자동 가져오기] 건너뜀: externalId={}, code={}", item.externalId(),
                            e.getErrorCode().getCode());
                    run.skip(e.getErrorCode().getCode());
                } catch (RuntimeException e) {
                    log.warn("[외부 자동 가져오기] 건너뜀(예상하지 못한 오류): externalId={}", item.externalId(), e);
                    run.skip(SKIP_ERROR);
                }
            }
        }
        return finish(run, total);
    }

    /** min(한 번 최대, 전체 상한 - 자동 가져온 상품 수), 0 미만이면 0 */
    int neededCount(long total) {
        return (int) Math.max(0, Math.min(properties.maxPerRun(), properties.maxTotalProducts() - total));
    }

    /**
     * 상품 하나 저장. 외부 상세는 트랜잭션 밖에서 미리 읽어 캐시에 넣고(가져오기 서비스가 같은 캐시를 다시 쓴다),
     * 가져오기·커버 업로드·자동 표시는 한 트랜잭션에서 한다. 실패하면 이미 저장한 커버 파일도 지운다.
     */
    void importOne(String externalId, PhysicalFormat format, Long categoryId, String source) {
        ExternalProductDetail detail = externalProductService.getCachedDetail(externalId);
        byte[] cover = coverImageRenderer.render(detail.name(), format, detail.releaseYear());

        List<String> storedUrls = new ArrayList<>();
        try {
            transactionTemplate.executeWithoutResult(status -> {
                ExternalProductImportResponse imported = importService.importProduct(externalId,
                        new ExternalProductImportRequest(categoryId, ItemCondition.NEW, null));
                productImageService.uploadImages(imported.productId(),
                                List.of(GeneratedImageFile.png(COVER_FILENAME, cover)))
                        .forEach(image -> storedUrls.add(image.imageUrl()));
                autoImportRepository.saveAndFlush(ExternalAutoImport.create(imported.productId(), source,
                        imported.externalId(), originCountry(imported.originCountry())));
                log.info("[외부 자동 가져오기] 저장: externalId={}, productId={}, 형식={}",
                        imported.externalId(), imported.productId(), format.label());
            });
        } catch (RuntimeException e) {
            storedUrls.forEach(url -> deleteQuietly(url, e));
            throw e;
        }
    }

    /** 한글 원산지 (공백이면 null, 50자 넘으면 자름 = group_buy.origin_country 길이) */
    public static String originCountry(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > MAX_ORIGIN_COUNTRY_LENGTH
                ? trimmed.substring(0, MAX_ORIGIN_COUNTRY_LENGTH) : trimmed;
    }

    /** 이름이 같은 카테고리(대소문자 무시)가 있으면 그 ID, 없으면 만든다 */
    Long ensureCategory() {
        String name = properties.categoryName().strip();
        return findCategoryId(name).orElseGet(() -> {
            try {
                Long id = categoryService.createCategory(new CategoryCreateRequest(name));
                log.info("[외부 자동 가져오기] 카테고리 \"{}\"가 없어 만들었습니다. categoryId={}", name, id);
                return id;
            } catch (CustomException e) {
                // 동시에 다른 곳에서 만든 경우
                return findCategoryId(name).orElseThrow(() -> e);
            }
        });
    }

    private Optional<Long> findCategoryId(String name) {
        return categoryService.getCategories().stream()
                .filter(c -> c.name().equalsIgnoreCase(name))
                .map(CategoryResponse::categoryId)
                .findFirst();
    }

    /** 429·설정 오류면 실행을 멈춘다 */
    private boolean stopsRun(CustomException e, Run run) {
        ErrorCode code = e.getErrorCode();
        if (code == ExternalProductErrorCode.TOO_MANY_REQUESTS) {
            run.stopReason = StopReason.RATE_LIMITED;
            return true;
        }
        if (code == ExternalProductErrorCode.NOT_CONFIGURED) {
            run.stopReason = StopReason.NOT_CONFIGURED;
            return true;
        }
        return false;
    }

    private Combo nextCombo() {
        List<String> keywords = properties.keywords();
        List<PhysicalFormat> formats = properties.physicalFormats();
        int combos = keywords.size() * formats.size();
        int c = Math.floorMod(cursor.getAndIncrement(), combos * Math.max(1, properties.maxSearchPages()));
        return new Combo(keywords.get(c % keywords.size()), formats.get((c / keywords.size()) % formats.size()),
                c / combos);
    }

    private AutoImportRunResult finish(Run run, long total) {
        AutoImportRunResult result = new AutoImportRunResult(Status.COMPLETED, run.needed, run.searches,
                run.searchedItems, run.created, run.calls, Map.copyOf(run.skipped), run.stopReason);
        log.info("[외부 자동 가져오기] 끝: 필요 {}개, 저장 {}개, 검색 {}회(항목 {}개), 외부 호출 {}/{}회, "
                        + "건너뜀 {}, 중단 이유 {}, 자동 가져온 상품 {}개(상한 {})",
                run.needed, run.created, run.searches, run.searchedItems, run.calls, properties.maxCallsPerRun(),
                run.skipped, run.stopReason, total + run.created, properties.maxTotalProducts());
        return result;
    }

    private void deleteQuietly(String url, RuntimeException cause) {
        try {
            fileStorageService.delete(url);
        } catch (RuntimeException deleteFailure) {
            log.warn("[외부 자동 가져오기] 실패한 상품의 커버 파일 정리 실패: {}", url, deleteFailure);
            cause.addSuppressed(deleteFailure);
        }
    }

    private record Combo(String keyword, PhysicalFormat format, int page) {
    }

    private static final class Run {
        final int needed;
        int searches;
        int searchedItems;
        int created;
        int calls;
        StopReason stopReason = StopReason.NONE;
        final Map<String, Integer> skipped = new TreeMap<>();
        final Set<String> tried = new HashSet<>();

        Run(int needed) {
            this.needed = needed;
        }

        void skip(String reason) {
            skipped.merge(reason, 1, Integer::sum);
        }
    }
}
