package com.shop.domain.external.service;

import com.shop.domain.category.service.CategoryService;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductImportRequest;
import com.shop.domain.external.dto.ExternalProductImportResponse;
import com.shop.domain.external.exception.ExternalProductAlreadyImportedException;
import com.shop.domain.external.repository.ExternalProductLinkRepository;
import com.shop.domain.external.refresh.ExternalProductSync;
import com.shop.domain.external.refresh.ExternalProductSyncRepository;
import com.shop.domain.product.dto.ProductCreateRequest;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.service.ProductService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 외부 상품 → 우리 상품 가져오기 (관리자). 저장은 ProductService(백엔드B)의 등록 서비스로 한다.
 * <p>
 * Discogs 약관(docs/external-product-guide.md): 저장은 CC0 필드(이름·형식·국가·연도·레이블)와 출처(externalId·URL)만.
 * 형식 목록(CC0)은 공동구매 가격 계산용 형식 정보(MediaInfo: 형식·장수·한정·박스)로 상품에 저장한다.
 * 이미지·가격(Restricted Data)은 저장하지 않는다. 이미지는 등록 뒤 관리자가 상품 이미지 업로드 API로 올린다.
 * <p>
 * 상품명 등은 요청 값을 믿지 않고 서버가 외부 API 상세를 읽어서 쓴다. (상세는 10분 캐시)
 * 외부 API 호출이 DB 트랜잭션·잠금을 붙잡지 않도록 이 서비스는 트랜잭션 없이 돌고, 저장만 ProductService 트랜잭션에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalProductImportService {

    public static final int MAX_NAME_LENGTH = 100;
    static final int MAX_URL_LENGTH = 500;

    private final ExternalProductService externalProductService;
    private final ExternalProductLinkRepository linkRepository;
    private final ProductService productService;
    private final CategoryService categoryService;
    private final ExternalProductSyncRepository syncRepository;
    private final Clock clock;

    /**
     * 가져오기. 순서: 이미 가져왔는지(EXTERNAL_005) → 카테고리(CATEGORY_001) → 외부 상세(EXTERNAL_001~004) → 저장.
     * 동시에 같은 상품을 가져오면 유니크 제약(uk_product_external)에 걸린 쪽이 EXTERNAL_005가 된다.
     */
    public ExternalProductImportResponse importProduct(String externalId, ExternalProductImportRequest request) {
        String source = externalProductService.currentSource();
        String id = externalId == null ? "" : externalId.trim();
        linkRepository.findProductId(source, id).ifPresent(productId -> {
            throw new ExternalProductAlreadyImportedException(productId);
        });
        categoryService.findCategory(request.categoryId()); // 외부 API를 부르기 전에 확인

        ExternalProductDetail detail = externalProductService.getCachedDetail(id);
        String name = truncate(detail.name(), MAX_NAME_LENGTH);
        boolean autoDescribed = request.description() == null || request.description().isBlank();
        String description = autoDescribed ? autoDescription(detail) : request.description().trim();
        String url = detail.sourceUrl() != null && detail.sourceUrl().length() <= MAX_URL_LENGTH
                ? detail.sourceUrl() : null;

        Long productId;
        try {
            productId = productService.createExternalProduct(
                    new ProductCreateRequest(request.categoryId(), name, description, null,
                            request.itemConditionOrDefault()),
                    detail.source(), detail.externalId(), url, MediaInfo.of(detail.formats()));
        } catch (DataIntegrityViolationException e) {
            Long existing = linkRepository.findProductId(detail.source(), detail.externalId()).orElseThrow(() -> e);
            throw new ExternalProductAlreadyImportedException(existing);
        }
        // 6시간 갱신 대상으로 등록 (방금 외부 데이터를 읽었으므로 마지막 갱신 = 지금). 관리자가 쓴 설명은 갱신하지 않는다
        // 저장에 실패해도 가져오기는 성공으로 두고, 갱신 스케줄러가 빠진 줄을 다음 실행에 채운다(backfill)
        try {
            syncRepository.save(ExternalProductSync.imported(productId, detail.source(), detail.externalId(), name,
                    autoDescribed ? description : null, LocalDateTime.now(clock)));
        } catch (RuntimeException e) {
            log.warn("[외부 상품] 갱신 대상 등록 실패 (다음 갱신 때 채움): productId={}", productId, e);
        }
        log.info("[외부 상품] 가져오기 완료: source={}, externalId={}, productId={}", detail.source(),
                detail.externalId(), productId);
        return new ExternalProductImportResponse(productId, name, detail.originCountry(), detail.source(),
                detail.externalId());
    }

    /** "형식 / 레이블 / 연도" (없는 칸은 뺀다). 예: "Vinyl, 12\" / Fondle 'Em Records / 1997" */
    public static String autoDescription(ExternalProductDetail detail) {
        List<String> parts = new ArrayList<>();
        if (detail.format() != null && !detail.format().isBlank()) {
            parts.add(detail.format());
        }
        if (detail.labels() != null && !detail.labels().isEmpty()) {
            parts.add(String.join(", ", detail.labels()));
        }
        if (detail.releaseYear() != null) {
            parts.add(String.valueOf(detail.releaseYear()));
        }
        return parts.isEmpty() ? null : String.join(" / ", parts);
    }

    /** 글자(코드 포인트) 기준으로 자른다. 잘리면 끝을 "…"로 */
    public static String truncate(String value, int max) {
        if (value == null || value.codePointCount(0, value.length()) <= max) {
            return value;
        }
        int end = value.offsetByCodePoints(0, max - 1);
        return value.substring(0, end) + "…";
    }
}
