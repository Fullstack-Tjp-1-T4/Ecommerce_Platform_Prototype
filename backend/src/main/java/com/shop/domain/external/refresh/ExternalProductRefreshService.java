package com.shop.domain.external.refresh;

import com.shop.domain.external.autoimport.ExternalAutoImportRepository;
import com.shop.domain.external.autoimport.ExternalAutoImportService;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.domain.external.exception.ExternalProductGoneException;
import com.shop.domain.external.refresh.ExternalProductSync.SyncStatus;
import com.shop.domain.external.refresh.RefreshRunResult.Status;
import com.shop.domain.external.refresh.RefreshRunResult.StopReason;
import com.shop.domain.external.service.ExternalProductImportService;
import com.shop.domain.external.service.ExternalProductService;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.domain.product.dto.ProductUpdateRequest;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.service.ProductService;
import com.shop.global.exception.CustomException;
import com.shop.global.exception.ErrorCode;
import com.shop.global.response.PageResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 외부 상품 6시간 갱신 (Discogs 약관: 고객에게 보여 주는 데이터는 6시간 안에 갱신).
 * <p>
 * 한 번 실행 흐름
 * <ol>
 *   <li>갱신 줄이 없는 기존 외부 상품(이 기능 전에 가져온 것)에 줄을 만든다. (DB만)</li>
 *   <li>ACTIVE이고 refreshAfter(5시간)보다 오래 갱신 안 된 상품을 안 읽은 것·오래된 것부터 최대 10개 고른다.</li>
 *   <li>상품마다 외부 상세를 다시 읽고(트랜잭션 밖), 바뀐 경우에만 이름·설명을 ProductService.updateProduct(백엔드B)로 바꾼다.
 *       형식 정보(형식·장수·한정·박스, 공동구매 가격 계산용)도 다르거나 비어 있으면 채운다 (외부 형식 목록이 비면 그대로).
 *       이 기능 전에 가져와 형식 정보가 없던 상품은 이때 채워져 공동구매 자동 오픈 대상이 된다.
 *       관리자가 고친 이름·직접 쓴 설명은 덮어쓰지 않는다. 이름이 바뀌어도 커버 이미지는 그대로 두고 로그만 남긴다.</li>
 *   <li>실제 HTTP 404가 2번 연속이면 GONE으로 바꾸고 updateProduct로 판매 중단(discontinued=true)한다.
 *       같은 트랜잭션에서 OPEN 공동구매만 FAILED로 바꾼다(GroupBuyService.failOpenGroupBuys, 백엔드B).
 *       SUCCESS·배송 중 공동구매는 그대로 둔다. 토스는 부르지 않고, 환불은 기존 실패 환불 스케줄러(재시도 포함)가 한다.
 *       1번만 404면 아무것도 하지 않는다.</li>
 * </ol>
 * 외부 호출은 한 번에 maxCallsPerRun(10)회까지. 429·토큰 오류면 그 실행은 멈추고, 다른 실패는 그 상품만 건너뛰어
 * 다음 실행(1시간 뒤)에 다시 시도한다.
 */
@Slf4j
@Service
public class ExternalProductRefreshService {

    static final String SKIP_NAME_EDITED = "NAME_EDITED_BY_ADMIN";
    static final String SKIP_SOURCE_MISMATCH = "SOURCE_MISMATCH";
    static final String SKIP_ERROR = "ERROR";

    private final ExternalProductRefreshProperties properties;
    private final ExternalProductService externalProductService;
    private final ProductService productService;
    private final ExternalProductSyncRepository syncRepository;
    private final ExternalAutoImportRepository autoImportRepository;
    private final GroupBuyService groupBuyService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public ExternalProductRefreshService(ExternalProductRefreshProperties properties,
                                         ExternalProductService externalProductService,
                                         ProductService productService,
                                         ExternalProductSyncRepository syncRepository,
                                         ExternalAutoImportRepository autoImportRepository,
                                         GroupBuyService groupBuyService,
                                         PlatformTransactionManager transactionManager,
                                         Clock clock) {
        this.properties = properties;
        this.externalProductService = externalProductService;
        this.productService = productService;
        this.syncRepository = syncRepository;
        this.autoImportRepository = autoImportRepository;
        this.groupBuyService = groupBuyService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** 외부에서 없어져 판매 중단한 상품 목록 (최근 것부터, OPEN 공동구매 수 포함) */
    public PageResponse<GoneExternalProductResponse> getGoneProducts(Pageable pageable) {
        return PageResponse.from(syncRepository.findGone(SyncStatus.GONE, GroupBuyStatus.OPEN, pageable));
    }

    /** 한 번 실행. 꺼져 있으면 아무것도 하지 않고, 앞 실행이 도는 중이면 바로 돌아온다 */
    public RefreshRunResult runOnce() {
        if (!properties.enabled()) {
            return RefreshRunResult.of(Status.DISABLED);
        }
        if (!running.compareAndSet(false, true)) {
            log.warn("[외부 상품 갱신] 앞 실행이 아직 끝나지 않아 이번 실행은 건너뜁니다.");
            return RefreshRunResult.of(Status.ALREADY_RUNNING);
        }
        try {
            return run();
        } catch (RuntimeException e) {
            log.error("[외부 상품 갱신] 실행 실패: {}", e.getClass().getSimpleName(), e);
            return RefreshRunResult.of(Status.FAILED);
        } finally {
            running.set(false);
        }
    }

    private RefreshRunResult run() {
        Run run = new Run();
        run.backfilled = backfill();

        String source = null;
        try {
            source = externalProductService.currentSource();
        } catch (CustomException e) {
            run.stopReason = StopReason.NOT_CONFIGURED;
        }
        if (source != null) {
            LocalDateTime before = LocalDateTime.now(clock).minus(properties.refreshAfter());
            List<ExternalProductSync> due = syncRepository.findDue(SyncStatus.ACTIVE, before,
                    PageRequest.of(0, properties.maxProductsPerRun()));
            for (ExternalProductSync sync : due) {
                if (run.calls >= properties.maxCallsPerRun()) {
                    run.stopReason = StopReason.CALL_LIMIT;
                    break;
                }
                if (!sync.getExternalSource().equals(source)) {
                    run.skip(SKIP_SOURCE_MISMATCH);
                    continue;
                }
                if (!refreshOne(sync, run)) {
                    break;
                }
            }
        }
        return finish(run);
    }

    /** 갱신 줄이 없는 외부 상품에 줄을 만든다 (아직 안 읽음 → 이번 실행부터 가장 먼저 갱신) */
    int backfill() {
        List<Object[]> rows = syncRepository.findProductsWithoutSync(PageRequest.of(0, properties.backfillPerRun()));
        int created = 0;
        for (Object[] row : rows) {
            try {
                syncRepository.saveAndFlush(ExternalProductSync.backfill((Long) row[0], (String) row[1],
                        (String) row[2], (String) row[3]));
                created++;
            } catch (RuntimeException e) {
                log.warn("[외부 상품 갱신] 갱신 줄 만들기 실패: productId={}", row[0], e);
            }
        }
        if (created > 0) {
            log.info("[외부 상품 갱신] 기존 외부 상품 {}개를 갱신 대상에 추가했습니다.", created);
        }
        return created;
    }

    /** 상품 하나. 실행을 멈춰야 하면(429·토큰 오류) false */
    private boolean refreshOne(ExternalProductSync sync, Run run) {
        Product product;
        try {
            product = productService.findProduct(sync.getProductId());
        } catch (CustomException e) {
            run.skip(e.getErrorCode().getCode());
            return true;
        }
        run.calls++;
        ExternalProductDetail detail;
        try {
            detail = externalProductService.getDetailForRefresh(sync.getExternalId());
        } catch (ExternalProductGoneException e) {
            handleNotFound(sync, run);
            return true;
        } catch (CustomException e) {
            if (stopsRun(e, run)) {
                return false;
            }
            markFailed(sync, run, e.getErrorCode().getCode());
            return true;
        } catch (RuntimeException e) {
            log.warn("[외부 상품 갱신] 외부 조회 실패: productId={}", sync.getProductId(), e);
            markFailed(sync, run, SKIP_ERROR);
            return true;
        }

        try {
            apply(sync, product, detail, run);
        } catch (RuntimeException e) {
            log.warn("[외부 상품 갱신] 반영 실패: productId={}", sync.getProductId(), e);
            markFailed(sync, run, e instanceof CustomException ce ? ce.getErrorCode().getCode() : SKIP_ERROR);
        }
        return true;
    }

    /** 바뀐 값만 상품에 반영하고 갱신 시각을 남긴다 (한 트랜잭션) */
    private void apply(ExternalProductSync sync, Product product, ExternalProductDetail detail, Run run) {
        Decision d = decide(sync, product.getName(), product.getDescription(), detail);
        if (d.nameEditedByAdmin()) {
            run.skip(SKIP_NAME_EDITED);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        MediaInfo media = detail.formats().isEmpty() ? null : MediaInfo.of(detail.formats());
        Boolean mediaChanged = transactionTemplate.execute(status -> {
            if (d.newName() != null || d.newDescription() != null) {
                productService.updateProduct(sync.getProductId(),
                        new ProductUpdateRequest(null, d.newName(), d.newDescription(), null, null, null));
            }
            syncRepository.findById(sync.getId()).orElseThrow()
                    .checked(d.syncedName(), d.syncedDescription(), d.changed(), now);
            String country = ExternalAutoImportService.originCountry(detail.originCountry());
            autoImportRepository.findByProductId(sync.getProductId())
                    .filter(a -> !Objects.equals(a.getOriginCountry(), country))
                    .ifPresent(a -> a.changeOriginCountry(country));
            return media != null && productService.updateMediaInfo(sync.getProductId(), media);
        });
        run.checked++;
        if (Boolean.TRUE.equals(mediaChanged)) {
            log.info("[외부 상품 갱신] 형식 정보 반영: productId={}, {}", sync.getProductId(), media);
        }
        if (d.changed()) {
            run.changed++;
            log.info("[외부 상품 갱신] 변경 반영: productId={}, 이름 {}, 설명 {}", sync.getProductId(),
                    d.newName() == null ? "그대로" : "\"" + product.getName() + "\" → \"" + d.newName() + "\"",
                    d.newDescription() == null ? "그대로" : "바뀜");
            if (d.newName() != null && autoImportRepository.existsByProductId(sync.getProductId())) {
                log.info("[외부 상품 갱신] 자동 가져온 상품 이름이 바뀌었지만 커버 이미지는 그대로 둡니다: productId={}",
                        sync.getProductId());
            }
        }
    }

    /**
     * 무엇을 바꿀지 정한다.
     * <ul>
     *   <li>이름: 상품의 지금 이름이 syncedName과 같을 때만 (다르면 관리자가 고친 것 → 그대로)</li>
     *   <li>설명: syncedDescription이 있고 지금 설명과 같을 때만. 처음 읽는 기존 상품(backfill)은
     *       지금 설명이 새 자동 설명과 같으면 그때부터 관리 대상으로 삼는다.</li>
     *   <li>외부 값이 비면(이름 없음·자동 설명을 만들 수 없음) 지우지 않는다.</li>
     * </ul>
     */
    static Decision decide(ExternalProductSync sync, String currentName, String currentDescription,
                           ExternalProductDetail detail) {
        String freshName = ExternalProductImportService.truncate(detail.name(),
                ExternalProductImportService.MAX_NAME_LENGTH);
        String freshDescription = ExternalProductImportService.autoDescription(detail);

        boolean nameManaged = Objects.equals(currentName, sync.getSyncedName());
        boolean hasFreshName = freshName != null && !freshName.isBlank();
        String newName = nameManaged && hasFreshName && !freshName.equals(currentName) ? freshName : null;
        String syncedName = nameManaged && hasFreshName ? freshName : sync.getSyncedName();
        boolean nameEditedByAdmin = !nameManaged && hasFreshName && !freshName.equals(currentName);

        String newDescription = null;
        String syncedDescription = sync.getSyncedDescription();
        if (syncedDescription != null && syncedDescription.equals(currentDescription)) {
            if (freshDescription != null && !freshDescription.equals(currentDescription)) {
                newDescription = freshDescription;
            }
            if (freshDescription != null) {
                syncedDescription = freshDescription;
            }
        } else if (syncedDescription == null && sync.getLastCheckedAt() == null && freshDescription != null
                && freshDescription.equals(currentDescription)) {
            syncedDescription = freshDescription; // 기존 상품의 자동 설명 → 이제부터 관리
        }
        return new Decision(newName, newDescription, syncedName, syncedDescription, nameEditedByAdmin);
    }

    record Decision(String newName, String newDescription, String syncedName, String syncedDescription,
                    boolean nameEditedByAdmin) {
        boolean changed() {
            return newName != null || newDescription != null;
        }
    }

    /**
     * HTTP 404. goneAfterNotFound번 연속이면 GONE + 판매 중단 + OPEN 공동구매 FAILED를 한 트랜잭션으로 한다
     * (하나라도 실패하면 모두 되돌리고 다음 실행에 다시 시도). 토스는 부르지 않는다.
     */
    private void handleNotFound(ExternalProductSync sync, Run run) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> failedGroupBuys = transactionTemplate.execute(status -> {
            ExternalProductSync row = syncRepository.findById(sync.getId()).orElseThrow();
            int count = row.notFound();
            if (count < properties.goneAfterNotFound()) {
                return null;
            }
            row.gone(now);
            productService.updateProduct(row.getProductId(),
                    new ProductUpdateRequest(null, null, null, null, null, true));
            return groupBuyService.failOpenGroupBuys(row.getProductId());
        });
        if (failedGroupBuys != null) {
            run.gone++;
            log.warn("[외부 상품 갱신] 외부에서 없어진 상품을 판매 중단했습니다: productId={}, externalId={}, "
                            + "FAILED로 바꾼 공동구매 {} (환불은 실패 환불 스케줄러)",
                    sync.getProductId(), sync.getExternalId(), failedGroupBuys);
        } else {
            run.notFound++;
            log.info("[외부 상품 갱신] 외부 404 (연속 {}번 되면 판매 중단): productId={}, externalId={}",
                    properties.goneAfterNotFound(), sync.getProductId(), sync.getExternalId());
        }
    }

    private void markFailed(ExternalProductSync sync, Run run, String reason) {
        run.skip(reason);
        try {
            transactionTemplate.executeWithoutResult(status ->
                    syncRepository.findById(sync.getId()).ifPresent(ExternalProductSync::failed));
        } catch (RuntimeException e) {
            log.warn("[외부 상품 갱신] 실패 수 기록 실패: productId={}", sync.getProductId(), e);
        }
    }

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

    private RefreshRunResult finish(Run run) {
        LocalDateTime now = LocalDateTime.now(clock);
        long stale = syncRepository.countStale(SyncStatus.ACTIVE, now.minus(properties.staleWarningAfter()));
        log.info("[외부 상품 갱신] 끝: 새 갱신 대상 {}개, 확인 {}개(바뀜 {}개), 404 {}개, 판매 중단 {}개, 외부 호출 {}/{}회, "
                        + "건너뜀 {}, 중단 이유 {}",
                run.backfilled, run.checked, run.changed, run.notFound, run.gone, run.calls,
                properties.maxCallsPerRun(), run.skipped, run.stopReason);
        if (stale > 0) {
            log.warn("[외부 상품 갱신] {}시간 넘게 갱신 안 된 외부 상품 {}개 (약관 6시간). 한 번 처리 수·주기를 늘리거나 실패 원인을 확인하세요.",
                    properties.staleWarningAfter().toHours(), stale);
        }
        List<Long> goneWithOpen = syncRepository.findGoneWithGroupBuyStatus(SyncStatus.GONE, GroupBuyStatus.OPEN);
        if (!goneWithOpen.isEmpty()) {
            log.warn("[외부 상품 갱신] 판매 중단한 외부 상품 중 OPEN 공동구매가 있는 상품 {}개: productId={} "
                    + "(GET /api/admin/external-products/gone)", goneWithOpen.size(), goneWithOpen);
        }
        return new RefreshRunResult(Status.COMPLETED, run.backfilled, run.checked, run.changed, run.notFound,
                run.gone, run.calls, Map.copyOf(run.skipped), run.stopReason, stale);
    }

    private static final class Run {
        int backfilled;
        int checked;
        int changed;
        int notFound;
        int gone;
        int calls;
        StopReason stopReason = StopReason.NONE;
        final Map<String, Integer> skipped = new TreeMap<>();

        void skip(String reason) {
            skipped.merge(reason, 1, Integer::sum);
        }
    }
}
