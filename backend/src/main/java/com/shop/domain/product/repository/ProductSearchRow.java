package com.shop.domain.product.repository;

import com.shop.domain.groupbuy.entity.GroupBuy;
import com.shop.domain.product.entity.Product;

/** 상품 목록 검색 결과 한 줄. groupBuy는 대표 공동구매(가장 최근 1건)이며 없으면 null */
public record ProductSearchRow(Product product, GroupBuy groupBuy) {
}
