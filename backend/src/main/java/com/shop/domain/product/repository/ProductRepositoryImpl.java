package com.shop.domain.product.repository;

import static com.shop.domain.category.entity.QCategory.category;
import static com.shop.domain.groupbuy.entity.QGroupBuy.groupBuy;
import static com.shop.domain.product.entity.QProduct.product;

import com.querydsl.core.Tuple;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.QGroupBuy;
import com.shop.domain.product.dto.ProductSearchCondition;
import com.shop.domain.product.dto.ProductSortType;
import com.shop.domain.product.dto.ShippingRegion;
import com.shop.domain.product.entity.ItemCondition;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

@RequiredArgsConstructor
public class ProductRepositoryImpl implements ProductRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<ProductSearchRow> search(ProductSearchCondition condition, LocalDateTime now, Pageable pageable) {
        List<Tuple> tuples = queryFactory
                .select(product, groupBuy)
                .from(product)
                .join(product.category, category).fetchJoin()
                .leftJoin(groupBuy).on(latestGroupBuyOfProduct())
                .where(searchConditions(condition, now))
                .orderBy(orderBy(condition.sortBy(), now))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        List<ProductSearchRow> content = tuples.stream()
                .map(tuple -> new ProductSearchRow(tuple.get(product), tuple.get(groupBuy)))
                .toList();

        JPAQuery<Long> countQuery = queryFactory
                .select(product.count())
                .from(product)
                .leftJoin(groupBuy).on(latestGroupBuyOfProduct())
                .where(searchConditions(condition, now));

        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    @Override
    public List<OriginCountryCount> countProductsByOriginCountry() {
        // 상품 목록 country 필터의 개수 쿼리와 같은 기준 (상품 + 대표 공동구매)
        return queryFactory
                .select(Projections.constructor(OriginCountryCount.class, groupBuy.originCountry, product.count()))
                .from(product)
                .join(groupBuy).on(latestGroupBuyOfProduct())
                .groupBy(groupBuy.originCountry)
                .fetch();
    }

    /** 대표 공동구매 = 그 상품의 가장 최근(id가 가장 큰) 공동구매 1건 */
    private BooleanExpression latestGroupBuyOfProduct() {
        QGroupBuy sub = new QGroupBuy("subGroupBuy");
        return groupBuy.product.eq(product)
                .and(groupBuy.id.eq(
                        JPAExpressions.select(sub.id.max()).from(sub).where(sub.product.eq(product))));
    }

    private BooleanExpression[] searchConditions(ProductSearchCondition condition, LocalDateTime now) {
        return new BooleanExpression[]{
                nameContains(condition.keyword()),
                categoryIdEq(condition.categoryId()),
                countryEq(condition.country()),
                itemConditionEq(condition.itemCondition()),
                discontinuedEq(condition.discontinued()),
                groupBuyStatusEq(condition.groupBuyStatus(), now),
                shippingRegionEq(condition.shippingRegion())
        };
    }

    private BooleanExpression nameContains(String keyword) {
        return keyword == null ? null : product.name.containsIgnoreCase(keyword);
    }

    private BooleanExpression categoryIdEq(Long categoryId) {
        return categoryId == null ? null : product.category.id.eq(categoryId);
    }

    /**
     * 대표 공동구매의 원산지가 같은 것 (공동구매 없는 상품은 빠짐). 부분 일치는 하지 않는다.
     * 앞뒤 공백과 대소문자는 무시한다: 저장된 값과 검색어 모두 앞뒤 공백을 지우고 소문자로 비교한다.
     * (DB 정렬 규칙에 따라 대소문자 구분이 달라지지 않게 하고, 원산지 목록 API의 합치는 기준과 맞춘다)
     */
    private BooleanExpression countryEq(String country) {
        return country == null ? null
                : groupBuy.originCountry.trim().lower().eq(country.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * 배송지 필터. REMOTE = 대표 공동구매(country 필터와 같은 기준)가 있고 제주·도서산간 배송 가능인 것 (공동구매 없는 상품은 빠짐).
     * 열이 생기기 전 행(NULL, 보정 전)은 가능으로 본다. DOMESTIC·null은 조건 없음.
     */
    private BooleanExpression shippingRegionEq(ShippingRegion region) {
        if (region != ShippingRegion.REMOTE) {
            return null;
        }
        return groupBuy.id.isNotNull()
                .and(groupBuy.remoteAreaShippable.isNull().or(groupBuy.remoteAreaShippable.isTrue()));
    }

    private BooleanExpression itemConditionEq(ItemCondition itemCondition) {
        return itemCondition == null ? null : product.itemCondition.eq(itemCondition);
    }

    private BooleanExpression discontinuedEq(Boolean discontinued) {
        return discontinued == null ? null : product.isDiscontinued.eq(discontinued);
    }

    /**
     * 대표 공동구매 상태 필터. OPEN은 "상태가 OPEN이고 마감 시각(end_at)이 지금보다 뒤"인 것만.
     * (마감 시각이 지나면 상태를 바꾸는 처리는 백엔드C 담당이라, 목록 조회에서만 걸러 낸다)
     */
    private BooleanExpression groupBuyStatusEq(GroupBuyStatus status, LocalDateTime now) {
        if (status == null) {
            return null;
        }
        if (status == GroupBuyStatus.OPEN) {
            return isOpenBefore(now);
        }
        return groupBuy.status.eq(status);
    }

    /**
     * 마감 임박순 묶음: 0 = 모집 중(OPEN이고 마감 전), 1 = 끝남(마감 시각 지남 또는 매진 등으로 마감됨), 2 = 공동구매 없음.
     * 매진으로 일찍 마감되면(C29) end_at은 미래로 남으므로 상태도 함께 본다.
     */
    private NumberExpression<Integer> deadlineGroup(LocalDateTime now) {
        return new CaseBuilder()
                .when(groupBuy.id.isNull()).then(2)
                .when(isOpenBefore(now)).then(0)
                .otherwise(1);
    }

    /** 남은 수량순 묶음: 0 = 진행 중(모집 중·마감 전이고 남은 수량 > 0), 1 = 끝남(마감·품절), 2 = 공동구매 없음 */
    private NumberExpression<Integer> remainingGroup(LocalDateTime now) {
        return new CaseBuilder()
                .when(groupBuy.id.isNull()).then(2)
                .when(isOpenBefore(now).and(remainingQuantity().gt(0))).then(0)
                .otherwise(1);
    }

    /** 모집 중: 상태가 OPEN이고 마감 시각 전 */
    private BooleanExpression isOpenBefore(LocalDateTime now) {
        return groupBuy.status.eq(GroupBuyStatus.OPEN).and(groupBuy.endAt.after(now));
    }

    /** 남은 수량 = 한정 수량 - 판매 수량 */
    private NumberExpression<Integer> remainingQuantity() {
        return groupBuy.maxCount.subtract(groupBuy.currentCount);
    }

    /** 정렬 기준 + 같으면 상품 id 큰 순 */
    private OrderSpecifier<?>[] orderBy(ProductSortType sortType, LocalDateTime now) {
        OrderSpecifier<Long> latest = product.id.desc();
        return switch (sortType) {
            case ACHIEVEMENT_RATE -> new OrderSpecifier<?>[]{
                    groupBuy.participantCount.multiply(100).divide(groupBuy.targetCount).desc().nullsLast(),
                    latest};
            case DEADLINE -> new OrderSpecifier<?>[]{deadlineGroup(now).asc(), groupBuy.endAt.asc(), latest};
            case REMAINING -> new OrderSpecifier<?>[]{remainingGroup(now).asc(), remainingQuantity().asc(), latest};
            case RATING -> new OrderSpecifier<?>[]{product.avgRating.desc(), product.reviewCount.desc(), latest};
            case LATEST -> new OrderSpecifier<?>[]{latest};
        };
    }
}
