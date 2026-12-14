package com.shop.domain.external.refresh;

import java.util.Map;

/**
 * 외부 상품 갱신 한 번 실행 결과 (로그·테스트용).
 *
 * @param backfilled  이번에 갱신 줄을 새로 만든 기존 외부 상품 수
 * @param checked     외부 API를 읽은 상품 수 (바뀜 + 그대로)
 * @param changed     이름·설명을 실제로 바꾼 상품 수
 * @param notFound    HTTP 404를 받은 상품 수 (아직 GONE 아님)
 * @param gone        이번에 GONE(판매 중단)으로 바꾼 상품 수
 * @param calls       외부 API 호출 수
 * @param skipped     건너뛴 이유별 개수 (에러 코드, NAME_EDITED_BY_ADMIN 등)
 * @param staleCount  실행 뒤에도 6시간 넘게 갱신 안 된 상품 수
 */
public record RefreshRunResult(Status status, int backfilled, int checked, int changed, int notFound, int gone,
                               int calls, Map<String, Integer> skipped, StopReason stopReason, long staleCount) {

    public enum Status {
        DISABLED,
        ALREADY_RUNNING,
        COMPLETED,
        FAILED
    }

    public enum StopReason {
        NONE,
        CALL_LIMIT,
        RATE_LIMITED,
        NOT_CONFIGURED
    }

    static RefreshRunResult of(Status status) {
        return new RefreshRunResult(status, 0, 0, 0, 0, 0, 0, Map.of(), StopReason.NONE, 0);
    }
}
