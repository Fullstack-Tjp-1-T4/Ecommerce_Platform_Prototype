package com.shop.domain.groupbuy.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인원 구간별 배송비 기존 행 보정. 서버가 시작할 때 한 번 돈다. (MaxPerMemberBackfill과 따로 동작)
 * <p>
 * ddl-auto: update가 shipping_fee_tier1~3(INT NOT NULL) 열을 추가하면 이미 있던 공동구매 행은 0이 된다.
 * 세 구간이 모두 0이고 배송비 총액이 있는 행만, 세 구간 모두 기존 1인 배송비 ceil(배송비 총액 / 목표 인원)으로 채운다.
 * 목표 달성(SUCCESS)했는데 확정 배송비가 없는 행은 최종 참여 인원의 구간 배송비로 채운다.
 * 기존 주문의 배송비(order_item.shipping_fee)도 같은 값이라 금액이 바뀌지 않고 차액 환불 대상도 생기지 않는다.
 * 채운 행은 조건에서 빠지므로 여러 번 돌아도 결과가 같다. 모든 환경에 반영된 뒤에는 지워도 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShippingTierBackfill implements ApplicationRunner {

    /** ceil(총액 / 목표 인원): H2(정수 나눗셈)와 MySQL(소수 나눗셈) 모두 같은 값이 되도록 floor((총액 + 목표 - 1) / 목표) */
    static final String TIERS_SQL = "update group_buy"
            + " set shipping_fee_tier1 = floor((total_shipping_fee + target_count - 1) / target_count),"
            + " shipping_fee_tier2 = floor((total_shipping_fee + target_count - 1) / target_count),"
            + " shipping_fee_tier3 = floor((total_shipping_fee + target_count - 1) / target_count)"
            + " where shipping_fee_tier1 = 0 and shipping_fee_tier2 = 0 and shipping_fee_tier3 = 0"
            + " and total_shipping_fee > 0 and target_count > 0";

    static final String FINAL_FEE_SQL = "update group_buy"
            + " set final_shipping_fee = case when participant_count >= 20 then shipping_fee_tier3"
            + " when participant_count >= 10 then shipping_fee_tier2 else shipping_fee_tier1 end"
            + " where status = 'SUCCESS' and final_shipping_fee is null";

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        backfill();
    }

    /** 보정한 행 수 (구간 배송비 + 확정 배송비)를 돌려준다 */
    @Transactional
    public int backfill() {
        int tiers = jdbcTemplate.update(TIERS_SQL);
        int finals = jdbcTemplate.update(FINAL_FEE_SQL);
        if (tiers > 0 || finals > 0) {
            log.info("[ShippingTierBackfill] 구간 배송비가 없던 공동구매 {}건을 기존 1인 배송비로, "
                    + "확정 배송비가 없던 목표 달성 공동구매 {}건을 최종 인원 구간으로 채웠습니다.", tiers, finals);
        }
        return tiers + finals;
    }
}
