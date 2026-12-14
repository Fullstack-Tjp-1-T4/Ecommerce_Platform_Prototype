package com.shop.domain.external.repository;

import com.shop.domain.product.entity.Product;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 외부 상품 ↔ 우리 상품 연결 조회 (product.external_source·external_id). 조회만 한다.
 * 상품 저장은 ProductService(백엔드B)를 통해서 한다.
 */
public interface ExternalProductLinkRepository extends Repository<Product, Long> {

    /** 이미 가져온 상품의 productId */
    @Query("select p.id from Product p where p.externalSource = :source and p.externalId = :externalId")
    Optional<Long> findProductId(@Param("source") String source, @Param("externalId") String externalId);

    /** 여러 외부 ID 중 이미 가져온 것: [externalId, productId] */
    @Query("select p.externalId, p.id from Product p"
            + " where p.externalSource = :source and p.externalId in :externalIds")
    List<Object[]> findProductIds(@Param("source") String source,
                                  @Param("externalIds") Collection<String> externalIds);
}
