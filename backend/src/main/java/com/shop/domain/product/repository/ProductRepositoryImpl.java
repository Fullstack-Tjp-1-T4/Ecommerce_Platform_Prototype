package com.shop.domain.product.repository;

import static com.shop.domain.category.entity.QCategory.category;
import static com.shop.domain.groupbuy.entity.QGroupBuy.groupBuy;
import static com.shop.domain.product.entity.QProduct.product;

import com.querydsl.core.Tuple;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.shop.domain.groupbuy.entity.GroupBuyStatus;
import com.shop.domain.groupbuy.entity.QGroupBuy;
import com.shop.domain.product.dto.ProductSearchCondition;
import com.shop.domain.product.dto.ProductSortType;
import com.shop.domain.product.entity.ItemCondition;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

@RequiredArgsConstructor
public class ProductRepositoryImpl implements ProductRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<ProductSearchRow> search(ProductSearchCondition condition, Pageable pageable) {
        List<Tuple> tuples = queryFactory
                .select(product, groupBuy)
                .from(product)
                .join(product.category, category).fetchJoin()
                .leftJoin(groupBuy).on(latestGroupBuyOfProduct())
                .where(searchConditions(condition))
                .orderBy(orderBy(condition.sortBy()))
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
                .where(searchConditions(condition));

        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    /** 대표 공동구매 = 그 상품의 가장 최근(id가 가장 큰) 공동구매 1건 */
    private BooleanExpression latestGroupBuyOfProduct() {
        QGroupBuy sub = new QGroupBuy("subGroupBuy");
        return groupBuy.product.eq(product)
                .and(groupBuy.id.eq(
                        JPAExpressions.select(sub.id.max()).from(sub).where(sub.product.eq(product))));
    }

    private BooleanExpression[] searchConditions(ProductSearchCondition condition) {
        return new BooleanExpression[]{
                nameContains(condition.keyword()),
                categoryIdEq(condition.categoryId()),
                itemConditionEq(condition.itemCondition()),
                discontinuedEq(condition.discontinued()),
                groupBuyStatusEq(condition.groupBuyStatus())
        };
    }

    private BooleanExpression nameContains(String keyword) {
        return keyword == null ? null : product.name.containsIgnoreCase(keyword);
    }

    private BooleanExpression categoryIdEq(Long categoryId) {
        return categoryId == null ? null : product.category.id.eq(categoryId);
    }

    private BooleanExpression itemConditionEq(ItemCondition itemCondition) {
        return itemCondition == null ? null : product.itemCondition.eq(itemCondition);
    }

    private BooleanExpression discontinuedEq(Boolean discontinued) {
        return discontinued == null ? null : product.isDiscontinued.eq(discontinued);
    }

    private BooleanExpression groupBuyStatusEq(GroupBuyStatus status) {
        return status == null ? null : groupBuy.status.eq(status);
    }

    /** 정렬 기준 + 같으면 상품 id 큰 순 */
    private OrderSpecifier<?>[] orderBy(ProductSortType sortType) {
        OrderSpecifier<Long> latest = product.id.desc();
        return switch (sortType) {
            case ACHIEVEMENT_RATE -> new OrderSpecifier<?>[]{
                    groupBuy.participantCount.multiply(100).divide(groupBuy.targetCount).desc().nullsLast(),
                    latest};
            case DEADLINE -> new OrderSpecifier<?>[]{groupBuy.endAt.asc().nullsLast(), latest};
            case RATING -> new OrderSpecifier<?>[]{product.avgRating.desc(), product.reviewCount.desc(), latest};
            case LATEST -> new OrderSpecifier<?>[]{latest};
        };
    }
}
