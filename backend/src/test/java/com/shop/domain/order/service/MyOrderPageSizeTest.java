package com.shop.domain.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** 내 주문 목록 한 페이지 크기 맞추기 (최대 100, 페이지 번호·정렬은 그대로) */
class MyOrderPageSizeTest {

    private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "id");

    @Test
    @DisplayName("100 이하는 그대로, 100보다 크면 100 (페이지 번호·정렬 유지)")
    void limitsTo100() {
        assertThat(OrderService.limitMyOrderPageSize(PageRequest.of(0, 1, NEWEST)).getPageSize()).isEqualTo(1);
        assertThat(OrderService.limitMyOrderPageSize(PageRequest.of(0, 100, NEWEST)).getPageSize()).isEqualTo(100);

        Pageable limited = OrderService.limitMyOrderPageSize(PageRequest.of(2, 500, NEWEST));
        assertThat(limited.getPageSize()).isEqualTo(OrderService.MY_ORDER_MAX_SIZE).isEqualTo(100);
        assertThat(limited.getPageNumber()).isEqualTo(2);
        assertThat(limited.getSort()).isEqualTo(NEWEST);

        assertThat(OrderService.limitMyOrderPageSize(PageRequest.of(0, 101)).getPageSize()).isEqualTo(100);
    }
}
