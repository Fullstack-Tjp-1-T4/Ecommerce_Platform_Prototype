package com.shop.domain.external.autoimport;

import java.util.Map;

/**
 * 자동 가져오기 한 번 실행 결과 (로그·테스트용).
 *
 * @param needed        이번에 저장하려던 수 = min(한 번 최대, 전체 상한 - 자동 가져온 상품 수)
 * @param searches      검색 호출 수
 * @param searchedItems 검색 결과 항목 수 (거른 뒤)
 * @param created       새로 저장한 상품 수
 * @param discogsCalls  외부 API 호출로 센 수 (검색 + 상세, 상세가 캐시에 있어도 1회로 센다)
 * @param skipped       건너뛴 이유별 개수 (ALREADY_IMPORTED, DUPLICATE_IN_RUN, 에러 코드 등)
 */
public record AutoImportRunResult(Status status, int needed, int searches, int searchedItems, int created,
                                  int discogsCalls, Map<String, Integer> skipped, StopReason stopReason) {

    public enum Status {
        /** EXTERNAL_AUTO_IMPORT_ENABLED=false */
        DISABLED,
        /** 앞 실행이 아직 도는 중 */
        ALREADY_RUNNING,
        /** 자동 가져온 상품이 전체 상한에 닿음 */
        NOTHING_TO_DO,
        COMPLETED,
        /** 카테고리 준비 등 실행 전체가 실패 */
        FAILED
    }

    public enum StopReason {
        /** 필요한 만큼 저장함 (또는 할 일 없음) */
        NONE,
        /** 한 번 실행 호출 한도(maxCallsPerRun)에 닿음 */
        CALL_LIMIT,
        /** 외부 API 429 (또는 서버 내 분당 한도) → 그 실행은 바로 멈춤 */
        RATE_LIMITED,
        /** 토큰 없음·잘못된 토큰·소스 설정 오류 (EXTERNAL_004) */
        NOT_CONFIGURED
    }

    static AutoImportRunResult of(Status status) {
        return new AutoImportRunResult(status, 0, 0, 0, 0, 0, Map.of(), StopReason.NONE);
    }
}
