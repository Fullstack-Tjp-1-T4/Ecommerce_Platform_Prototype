package com.shop.domain.product.repository;

import com.shop.domain.product.dto.ProductSearchCondition;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** QueryDSL로 구현하는 상품 조회 (구현: ProductRepositoryImpl) */
public interface ProductRepositoryCustom {

    /**
     * 상품 목록 검색. 카테고리와 대표 공동구매(가장 최근 1건)를 함께 가져온다. pageable의 sort는 쓰지 않는다.
     * now는 마감 여부 판단 기준 시각 (groupBuyStatus=OPEN 필터, DEADLINE 정렬에 사용)
     */
    Page<ProductSearchRow> search(ProductSearchCondition condition, LocalDateTime now, Pageable pageable);

    /**
     * 원산지별 상품 수. 상품의 대표 공동구매(가장 최근 1건) 원산지로 묶어 센다 (공동구매 상태 무관, 공동구매 없는 상품은 빠짐).
     * 원산지 값 그대로 묶으므로 공백·대소문자 정리는 부르는 쪽에서 한다. SQL 1번
     */
    List<OriginCountryCount> countProductsByOriginCountry();
}
