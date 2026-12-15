package com.shop.domain.external.client;

import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductSearchResult;

/**
 * 외부 상품 API 클라이언트. 소스마다 하나씩 구현한다. (지금은 Discogs, 나중에 eBay 등)
 * 어떤 구현을 쓸지는 EXTERNAL_PRODUCT_SOURCE(app.external-product.source)와 {@link #source()}를 비교해 고른다.
 * <p>
 * 구현 규칙
 * <ul>
 *   <li>실물 형식(Vinyl·CD·Cassette)만 돌려주고, 디지털(File)이 섞였거나 이미지가 없는 상품은 뺀다.</li>
 *   <li>실패는 ExternalProductErrorCode의 CustomException으로 던진다. (429 → EXTERNAL_002, 통신 실패 → EXTERNAL_003)</li>
 *   <li>인증 값(토큰 등)은 예외 메시지·로그에 넣지 않는다.</li>
 * </ul>
 */
public interface ExternalProductClient {

    /** 설정값 EXTERNAL_PRODUCT_SOURCE와 비교할 이름 (소문자, 예: "discogs") */
    String source();

    /**
     * 키워드 검색.
     *
     * @param page 0부터 시작
     */
    ExternalProductSearchResult search(String keyword, PhysicalFormat format, int page);

    /** 단건 상세 (참고 가격 포함). 없거나 미리보기 대상이 아니면 EXTERNAL_001 */
    ExternalProductDetail getDetail(String externalId);

    /**
     * 갱신용 단건 상세. 미리보기 조건(실물 형식·이미지)으로 거르지 않는다 (가져온 뒤 이미지가 빠져도 이름 등은 갱신).
     * 외부 API가 실제로 404를 주면 {@link com.shop.domain.external.exception.ExternalProductGoneException}.
     * 기본 구현은 getDetail과 같다 (구분이 필요 없는 소스).
     */
    default ExternalProductDetail getDetailForRefresh(String externalId) {
        return getDetail(externalId);
    }
}
