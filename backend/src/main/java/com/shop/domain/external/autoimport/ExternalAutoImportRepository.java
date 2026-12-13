package com.shop.domain.external.autoimport;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ExternalAutoImportRepository extends JpaRepository<ExternalAutoImport, Long> {

    /** 자동 가져온 상품 목록 (최근 것부터). 관리자 조회 API와 공동구매 자동 오픈(백엔드B)에서 쓴다 */
    @Query(value = "select new com.shop.domain.external.autoimport.AutoImportedProductResponse("
            + "a.productId, p.name, p.thumbnailUrl, a.externalSource, a.externalId, p.externalUrl,"
            + " a.originCountry, a.createdAt)"
            + " from ExternalAutoImport a, Product p where p.id = a.productId",
            countQuery = "select count(a) from ExternalAutoImport a")
    Page<AutoImportedProductResponse> findAutoImportedProducts(Pageable pageable);

    /** 자동 가져온 상품 ID 전체 (오래된 것부터) */
    @Query("select a.productId from ExternalAutoImport a order by a.id")
    List<Long> findAllProductIds();

    boolean existsByProductId(Long productId);

    java.util.Optional<ExternalAutoImport> findByProductId(Long productId);
}
