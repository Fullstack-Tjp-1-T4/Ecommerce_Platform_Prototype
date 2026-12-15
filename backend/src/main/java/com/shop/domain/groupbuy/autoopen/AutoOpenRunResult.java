package com.shop.domain.groupbuy.autoopen;

import java.util.Map;

/**
 * 공동구매 자동 오픈 한 번 실행 결과 (로그·테스트용).
 *
 * @param status     실행 상태
 * @param candidates 대상 상품 수 (한 번 최대 maxPerRun개)
 * @param opened     새로 연 공동구매 수
 * @param skipped    건너뛴 이유별 수 (에러 코드 또는 SKIP_*)
 */
public record AutoOpenRunResult(Status status, int candidates, int opened, Map<String, Integer> skipped) {

    public enum Status {
        /** 설정으로 꺼짐 */
        DISABLED,
        /** 앞 실행이 아직 도는 중 */
        ALREADY_RUNNING,
        COMPLETED,
        /** 대상 조회 등 실행 자체가 실패 */
        FAILED
    }

    public static AutoOpenRunResult of(Status status) {
        return new AutoOpenRunResult(status, 0, 0, Map.of());
    }
}
