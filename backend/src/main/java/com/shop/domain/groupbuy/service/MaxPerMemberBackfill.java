package com.shop.domain.groupbuy.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 1인당 최대 구매 수량(max_per_member) 기존 행 보정. 서버가 시작할 때 한 번 돈다.
 * <p>
 * ddl-auto: update가 max_per_member(INT NOT NULL) 열을 추가하면 이미 있던 공동구매 행은 0이 되고,
 * 0이면 아무도 살 수 없다. 그래서 1 미만인 행만 등록 규칙의 상한 floor(한정 수량 / 목표 인원)(최소 1)으로 채운다.
 * 1 이상인 행은 건드리지 않으므로 여러 번 돌아도 결과가 같다. 모든 환경(로컬·EC2)에 반영된 뒤에는 지워도 된다.
 * <p>
 * 이미 1인당 수량을 넘게 산 기존 주문은 그대로 둔다. (그 회원은 더 살 수 없을 뿐이고,
 * 매진인데 인원이 미달이면 기존 규칙대로 FAILED 후 자동 환불된다)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MaxPerMemberBackfill implements ApplicationRunner {

    static final String BACKFILL_SQL = "update group_buy"
            + " set max_per_member = greatest(1, floor(max_count / target_count))"
            + " where max_per_member < 1 and target_count > 0";

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        backfill();
    }

    /** 보정한 행 수를 돌려준다 */
    @Transactional
    public int backfill() {
        int updated = jdbcTemplate.update(BACKFILL_SQL);
        if (updated > 0) {
            log.info("[MaxPerMemberBackfill] 1인당 최대 구매 수량이 없던 공동구매 {}건을 floor(한정 수량 / 목표 인원)으로 채웠습니다.",
                    updated);
        }
        return updated;
    }
}
