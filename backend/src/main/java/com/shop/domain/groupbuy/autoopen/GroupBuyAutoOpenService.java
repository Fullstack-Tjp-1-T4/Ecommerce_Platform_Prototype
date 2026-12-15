package com.shop.domain.groupbuy.autoopen;

import com.shop.domain.groupbuy.autoopen.AutoOpenRunResult.Status;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.groupbuy.service.GroupBuyService;
import com.shop.global.exception.CustomException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * 공동구매 자동 오픈: 자동 가져온 외부 상품(Discogs)에 OPEN 공동구매가 없으면 기본값으로 연다. (백엔드B)
 * <p>
 * 기본값은 GroupBuyPricingPolicy(목표 10명, 한정 30개, 1인 최대 3개, 기간 14일, 배송비는 #41 인원 구간 방식 세 값).
 * SUCCESS·FAILED로 끝나면 다음 실행에서 바로 다시 연다. 단종 상품과 관리자가 직접 가져온 상품은 열지 않는다.
 * 형식 정보가 없는 상품(이 기능 전에 가져온 상품)은 건너뛰고, 외부 상품 갱신이 형식 정보를 채우면 그다음 실행에서 연다.
 * 외부 API는 부르지 않는다 (가져오기 때 상품에 저장한 형식 정보로 가격을 정한다).
 * <p>
 * 상품 하나 = 한 트랜잭션(GroupBuyService.openAuto). 실패하면 그 상품만 건너뛰고 다음 실행에 다시 시도한다.
 * 관리자 등록과 겹치면 상품 행 잠금으로 한쪽만 열린다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupBuyAutoOpenService {

    /** 자동 가져오기 때 국가를 몰랐으면 쓰는 원산지 */
    public static final String DEFAULT_ORIGIN_COUNTRY = "해외";
    static final String SKIP_NOT_NEEDED = "NOT_NEEDED";
    static final String SKIP_ERROR = "ERROR";

    private final GroupBuyAutoOpenProperties properties;
    private final GroupBuyRepository groupBuyRepository;
    private final GroupBuyService groupBuyService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    /** 한 번 실행. 꺼져 있으면 아무것도 하지 않고, 앞 실행이 도는 중이면 바로 돌아온다 */
    public AutoOpenRunResult runOnce() {
        if (!properties.enabled()) {
            return AutoOpenRunResult.of(Status.DISABLED);
        }
        if (!running.compareAndSet(false, true)) {
            log.warn("[공동구매 자동 오픈] 앞 실행이 아직 끝나지 않아 이번 실행은 건너뜁니다.");
            return AutoOpenRunResult.of(Status.ALREADY_RUNNING);
        }
        try {
            return run();
        } catch (RuntimeException e) {
            log.error("[공동구매 자동 오픈] 실행 실패: {}", e.getClass().getSimpleName(), e);
            return AutoOpenRunResult.of(Status.FAILED);
        } finally {
            running.set(false);
        }
    }

    private AutoOpenRunResult run() {
        List<AutoOpenCandidate> candidates =
                groupBuyRepository.findAutoOpenCandidates(PageRequest.of(0, properties.maxPerRun()));
        int opened = 0;
        Map<String, Integer> skipped = new TreeMap<>();
        for (AutoOpenCandidate candidate : candidates) {
            try {
                Optional<Long> groupBuyId = groupBuyService.openAuto(candidate.productId(),
                        originCountry(candidate.originCountry()));
                if (groupBuyId.isPresent()) {
                    opened++;
                    log.info("[공동구매 자동 오픈] 열림: productId={}, groupBuyId={}", candidate.productId(),
                            groupBuyId.get());
                } else {
                    skipped.merge(SKIP_NOT_NEEDED, 1, Integer::sum); // 그사이 단종됐거나 누가 먼저 엶
                }
            } catch (CustomException e) {
                log.warn("[공동구매 자동 오픈] 건너뜀: productId={}, code={}", candidate.productId(),
                        e.getErrorCode().getCode());
                skipped.merge(e.getErrorCode().getCode(), 1, Integer::sum);
            } catch (RuntimeException e) {
                log.warn("[공동구매 자동 오픈] 건너뜀(예상하지 못한 오류): productId={}", candidate.productId(), e);
                skipped.merge(SKIP_ERROR, 1, Integer::sum);
            }
        }
        if (!candidates.isEmpty()) {
            log.info("[공동구매 자동 오픈] 끝: 대상 {}개, 열림 {}개, 건너뜀 {}", candidates.size(), opened, skipped);
        }
        return new AutoOpenRunResult(Status.COMPLETED, candidates.size(), opened, Map.copyOf(skipped));
    }

    /** 원산지가 비어 있으면 "해외" */
    static String originCountry(String value) {
        return value == null || value.isBlank() ? DEFAULT_ORIGIN_COUNTRY : value.trim();
    }
}
