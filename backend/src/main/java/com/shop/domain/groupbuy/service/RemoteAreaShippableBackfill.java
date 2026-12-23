package com.shop.domain.groupbuy.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 제주·도서산간 배송 가능 여부(remote_area_shippable) 기존 행 보정. 서버가 시작할 때 한 번 돈다.
 * <p>
 * 열을 nullable로 두었으므로 ddl-auto: update가 열을 붙이면 기존 공동구매 행은 false가 아니라 NULL이 된다.
 * NULL인 행만 true(배송 가능, 기본값)로 채운다. 새로 등록하는 행은 늘 true/false가 들어가 NULL이 생기지 않고,
 * 관리자가 false로 등록한 행은 조건에서 빠지므로 바뀌지 않는다. 여러 번 돌아도 결과가 같다.
 * 보정 전이라도 GroupBuy.isRemoteAreaShippable과 상품 목록 필터는 NULL을 true로 본다. 모든 환경에 반영된 뒤에는 지워도 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteAreaShippableBackfill implements ApplicationRunner {

    static final String BACKFILL_SQL = "update group_buy set remote_area_shippable = true"
            + " where remote_area_shippable is null";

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
            log.info("[RemoteAreaShippableBackfill] 제주·도서산간 배송 가능 여부가 없던 공동구매 {}건을 가능(true)으로 채웠습니다.",
                    updated);
        }
        return updated;
    }
}
