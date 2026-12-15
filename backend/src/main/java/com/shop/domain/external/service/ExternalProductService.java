package com.shop.domain.external.service;

import com.shop.domain.external.client.ExternalProductClient;
import com.shop.domain.external.client.PhysicalFormat;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.dto.ExternalProductSummary;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.domain.external.repository.ExternalProductLinkRepository;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 외부 상품 미리보기 (관리자). DB에는 저장하지 않는다. (저장 방식은 백엔드B와 정한 뒤 추가)
 * 설정값 source에 맞는 ExternalProductClient를 골라 부르고, 단건 상세는 짧게 캐시한다.
 * 목록·상세에는 이미 우리 상품으로 가져왔는지(imported, productId)를 붙인다. (가져오기는 ExternalProductImportService)
 */
@Slf4j
@Service
public class ExternalProductService {

    static final int MAX_KEYWORD_LENGTH = 100;
    static final int MAX_PAGE = 199;

    private final ExternalProductClient client;
    private final ExternalProductProperties properties;
    private final ExternalProductLinkRepository linkRepository;
    private final Clock clock;
    private final Map<String, CachedDetail> detailCache = new ConcurrentHashMap<>();

    public ExternalProductService(List<ExternalProductClient> clients, ExternalProductProperties properties,
                                  ExternalProductLinkRepository linkRepository, Clock clock) {
        String source = properties.source() == null ? "" : properties.source().trim().toLowerCase(Locale.ROOT);
        this.client = clients.stream().filter(c -> c.source().equals(source)).findFirst().orElse(null);
        this.properties = properties;
        this.linkRepository = linkRepository;
        this.clock = clock;
        if (client == null) {
            log.error("[외부 상품] EXTERNAL_PRODUCT_SOURCE={}에 맞는 클라이언트가 없습니다. 사용 가능: {}", source,
                    clients.stream().map(ExternalProductClient::source).toList());
        }
    }

    /** 키워드 검색 (page는 0부터, format은 Vinyl·CD·Cassette 중 하나, 비우면 Vinyl) */
    public ExternalProductSearchResult search(String keyword, String format, int page) {
        String trimmed = keyword == null ? "" : keyword.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_KEYWORD_LENGTH) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT,
                    "keyword: 검색어는 1~" + MAX_KEYWORD_LENGTH + "자로 입력해 주세요.");
        }
        if (page < 0 || page > MAX_PAGE) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT, "page: 페이지는 0~" + MAX_PAGE + " 사이여야 합니다.");
        }
        ExternalProductSearchResult result = client().search(trimmed, PhysicalFormat.from(format), page);
        return withImports(result);
    }

    /** 지금 쓰는 외부 소스 이름 (예: "discogs"). 설정 오류면 EXTERNAL_004 */
    public String currentSource() {
        return client().source();
    }

    /** 단건 상세 (참고 가격 포함). 같은 상품은 detailCacheTtl 동안 캐시한 값을 돌려준다 */
    public ExternalProductDetail getDetail(String externalId) {
        ExternalProductDetail detail = getCachedDetail(externalId);
        return detail.withImport(linkRepository.findProductId(detail.source(), detail.externalId()).orElse(null));
    }

    /**
     * 갱신용 상세 (캐시 안 씀, 미리보기 조건으로 거르지 않음). 실제로 없어졌으면 ExternalProductGoneException(EXTERNAL_001)
     */
    public ExternalProductDetail getDetailForRefresh(String externalId) {
        return client().getDetailForRefresh(externalId == null ? null : externalId.trim());
    }

    /** 외부 API 상세 (캐시 사용, 가져오기 여부는 붙이지 않음). 자동 등록이 트랜잭션 밖에서 미리 읽어 둘 때도 쓴다 */
    public ExternalProductDetail getCachedDetail(String externalId) {
        ExternalProductClient current = client();
        String key = current.source() + ":" + (externalId == null ? "" : externalId.trim());
        Instant now = clock.instant();
        CachedDetail cached = detailCache.get(key);
        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.detail();
        }
        ExternalProductDetail detail = current.getDetail(externalId == null ? null : externalId.trim());
        if (detailCache.size() >= properties.detailCacheMaxSize()) {
            detailCache.entrySet().removeIf(e -> !now.isBefore(e.getValue().expiresAt()));
            if (detailCache.size() >= properties.detailCacheMaxSize()) {
                detailCache.clear(); // 만료 전 항목만으로 가득 차면 통째로 비운다 (미리보기용이라 충분)
            }
        }
        detailCache.put(key, new CachedDetail(detail, now.plus(properties.detailCacheTtl())));
        return detail;
    }

    private ExternalProductSearchResult withImports(ExternalProductSearchResult result) {
        if (result.content().isEmpty()) {
            return result;
        }
        Map<String, Long> imported = new HashMap<>();
        for (Object[] row : linkRepository.findProductIds(result.source(),
                result.content().stream().map(ExternalProductSummary::externalId).toList())) {
            imported.put((String) row[0], (Long) row[1]);
        }
        List<ExternalProductSummary> content = result.content().stream()
                .map(s -> s.withImport(imported.get(s.externalId())))
                .toList();
        return new ExternalProductSearchResult(result.source(), content, result.page(), result.size(),
                result.totalPages(), result.hasNext(), result.excludedCount());
    }

    private ExternalProductClient client() {
        if (client == null) {
            throw new CustomException(ExternalProductErrorCode.NOT_CONFIGURED);
        }
        return client;
    }

    private record CachedDetail(ExternalProductDetail detail, Instant expiresAt) {
    }
}
