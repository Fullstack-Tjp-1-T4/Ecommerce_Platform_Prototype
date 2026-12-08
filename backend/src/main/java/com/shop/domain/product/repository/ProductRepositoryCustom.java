package com.shop.domain.product.repository;

import com.shop.domain.product.dto.ProductSearchCondition;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** QueryDSL로 구현하는 상품 조회 (구현: ProductRepositoryImpl) */
public interface ProductRepositoryCustom {

    /**
     * 상품 목록 검색. 카테고리와 대표 공동구매(가장 최근 1건)를 함께 가져온다. pageable의 sort는 쓰지 않는다.
     * now는 마감 여부 판단 기준 시각 (groupBuyStatus=OPEN 필터, DEADLINE 정렬에 사용)
     */
    Page<ProductSearchRow> search(ProductSearchCondition condition, LocalDateTime now, Pageable pageable);
}
