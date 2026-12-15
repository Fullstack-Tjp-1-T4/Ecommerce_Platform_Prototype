package com.shop.domain.external.client.discogs;

import com.shop.domain.external.client.ExternalProductClient;
import com.shop.domain.external.client.OriginCountries;
import com.shop.domain.external.client.PhysicalFormat;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.client.discogs.DiscogsResponses.Artist;
import com.shop.domain.external.client.discogs.DiscogsResponses.Format;
import com.shop.domain.external.client.discogs.DiscogsResponses.Image;
import com.shop.domain.external.client.discogs.DiscogsResponses.Label;
import com.shop.domain.external.client.discogs.DiscogsResponses.Release;
import com.shop.domain.external.client.discogs.DiscogsResponses.SearchItem;
import com.shop.domain.external.client.discogs.DiscogsResponses.SearchResponse;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.dto.ExternalProductSummary;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.domain.external.exception.ExternalProductGoneException;
import com.shop.domain.product.entity.MediaInfo;
import com.shop.domain.product.entity.ReleaseFormat;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Discogs API로 실물 음반(Vinyl·CD·Cassette)을 검색·조회한다. 빈 등록은 DiscogsConfig에서 한다.
 * <ul>
 *   <li>인증: {@code Authorization: Discogs token=...}, Discogs 규칙대로 User-Agent를 붙인다.</li>
 *   <li>검색은 format 조건을 걸어 보내고, 응답의 formats[].name으로 한 번 더 거른다.
 *       File(디지털)이 하나라도 있으면 빼고, 이름이 Vinyl·CD·Cassette 밖이면(DVD 등) 뺀다.
 *       Box Set은 Vinyl·CD·Cassette와 함께 있을 때만 통과한다 (Box Set만 있거나 DVD 등이 섞이면 뺀다).</li>
 *   <li>이미지가 비었거나 Discogs 자리표시 이미지(spacer.gif)면 뺀다.</li>
 *   <li>보내기 전에 분당 요청 수를 확인하고, 넘으면 Discogs를 부르지 않고 EXTERNAL_002(429)로 끝낸다.</li>
 * </ul>
 * 토큰은 헤더에만 넣는다. 예외 메시지·로그에는 요청 URL이나 헤더를 넣지 않는다.
 */
@Slf4j
public class DiscogsProductClient implements ExternalProductClient {

    public static final String SOURCE = "discogs";

    /** Discogs가 동명이인을 구분하려고 이름 뒤에 붙이는 번호. 예: "Cage (2)" */
    private static final Pattern NAME_SUFFIX = Pattern.compile("\\s\\(\\d+\\)(?=$|\\s|,)");
    private static final Pattern NUMERIC_ID = Pattern.compile("\\d{1,12}");
    private static final String PLACEHOLDER_IMAGE = "spacer.gif";

    /** 걸러진 이유 (로그용) */
    enum Exclusion { DIGITAL, UNSUPPORTED_FORMAT, NO_IMAGE }

    private final RestClient restClient;
    private final DiscogsProperties properties;
    private final RequestRateLimiter rateLimiter;

    public DiscogsProductClient(RestClient.Builder restClientBuilder, DiscogsProperties properties,
                                RequestRateLimiter rateLimiter) {
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                    throw toException(response.getStatusCode());
                })
                .build();
    }

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public ExternalProductSearchResult search(String keyword, PhysicalFormat format, int page) {
        SearchResponse response = call("검색", () -> restClient.get()
                .uri(uri -> uri.path("/database/search")
                        .queryParam("q", keyword)
                        .queryParam("type", "release")
                        .queryParam("format", format.label())
                        .queryParam("per_page", properties.perPage())
                        .queryParam("page", page + 1) // Discogs는 1부터
                        .build())
                .headers(this::authorize)
                .retrieve()
                .body(SearchResponse.class));

        List<SearchItem> items = response.results() == null ? List.of() : response.results();
        Map<Exclusion, Integer> excluded = new EnumMap<>(Exclusion.class);
        List<ExternalProductSummary> content = new ArrayList<>();
        for (SearchItem item : items) {
            Exclusion reason = exclusionOf(formatNames(item), item.coverImage());
            if (reason != null) {
                excluded.merge(reason, 1, Integer::sum);
                continue;
            }
            content.add(ExternalProductSummary.of(String.valueOf(item.id()), cleanSearchTitle(item.title()),
                    item.coverImage(), item.country(), OriginCountries.toKorean(item.country()),
                    searchFormatText(item)));
        }
        int excludedCount = excluded.values().stream().mapToInt(Integer::intValue).sum();
        log.info("[외부 상품] discogs 검색: keyword=\"{}\", format={}, page={}, 받은 항목 {}건, 통과 {}건, 제외 {}건 {}",
                keyword, format.label(), page, items.size(), content.size(), excludedCount, excluded);

        int totalPages = response.pagination() == null ? 0 : response.pagination().pages();
        return new ExternalProductSearchResult(SOURCE, content, page, properties.perPage(), totalPages,
                page + 1 < totalPages, excludedCount);
    }

    @Override
    public ExternalProductDetail getDetail(String externalId) {
        Release release = fetchRelease(externalId);
        String image = primaryImage(release.images());
        Exclusion reason = exclusionOf(namesOf(release.formats()), image);
        if (reason != null) {
            log.info("[외부 상품] discogs 상세 제외: externalId={}, 이유={}", externalId, reason);
            throw new CustomException(ExternalProductErrorCode.NOT_FOUND);
        }
        return toDetail(release, image);
    }

    /** 갱신용: 형식·이미지로 거르지 않는다. 실제 HTTP 404면 ExternalProductGoneException */
    @Override
    public ExternalProductDetail getDetailForRefresh(String externalId) {
        Release release = fetchRelease(externalId);
        return toDetail(release, primaryImage(release.images()));
    }

    private Release fetchRelease(String externalId) {
        if (externalId == null || !NUMERIC_ID.matcher(externalId).matches()) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT, "externalId: Discogs 상품 ID는 숫자여야 합니다.");
        }
        return call("상세", () -> restClient.get()
                .uri("/releases/{id}", externalId)
                .headers(this::authorize)
                .retrieve()
                .body(Release.class));
    }

    private ExternalProductDetail toDetail(Release release, String image) {
        List<String> imageUrls = new ArrayList<>();
        if (image != null) {
            imageUrls.add(image);
        }
        if (release.images() != null) {
            release.images().stream().map(Image::uri)
                    .filter(uri -> isUsableImage(uri) && !uri.equals(image))
                    .forEach(imageUrls::add);
        }
        List<String> labels = release.labels() == null ? List.of() : release.labels().stream()
                .map(Label::name).filter(Objects::nonNull).map(DiscogsProductClient::stripNameSuffix)
                .distinct().toList();
        return new ExternalProductDetail(SOURCE, String.valueOf(release.id()),
                releaseName(release.artists(), release.title()), image, imageUrls,
                release.country(), OriginCountries.toKorean(release.country()), formatText(release.formats()),
                release.lowestPrice(), release.numForSale(), release.estimatedWeight(),
                release.year() == null || release.year() <= 0 ? null : release.year(),
                labels, release.uri(), false, null, releaseFormats(release.formats()));
    }

    /** 형식 목록 (이름·장수·설명·자유 입력 설명). 장수가 숫자가 아니거나 비면 1 */
    static List<ReleaseFormat> releaseFormats(List<Format> formats) {
        if (formats == null) {
            return List.of();
        }
        return formats.stream().filter(f -> f != null && f.name() != null)
                .map(f -> new ReleaseFormat(f.name(), parseQuantity(f.qty()), f.descriptions(),
                        f.text() == null || f.text().isBlank() ? null : f.text().trim()))
                .toList();
    }

    private static int parseQuantity(String qty) {
        if (qty == null || !qty.trim().matches("\\d{1,6}")) {
            return 1;
        }
        return Math.max(1, Integer.parseInt(qty.trim()));
    }

    // ---------------- 거르기 ----------------

    /**
     * 걸러야 하면 이유, 아니면 null. 순서: 디지털 → 지원하지 않는 형식 → 이미지 없음.
     * Box Set은 빼고 본 나머지가 하나 이상이고 모두 Vinyl·CD·Cassette여야 한다 (Box Set만 있으면 지원하지 않는 형식).
     */
    static Exclusion exclusionOf(Collection<String> formatNames, String imageUrl) {
        if (formatNames.stream().anyMatch(PhysicalFormat.DIGITAL::equalsIgnoreCase)) {
            return Exclusion.DIGITAL;
        }
        List<String> media = formatNames.stream().filter(name -> !MediaInfo.isBoxSet(name)).toList();
        if (media.isEmpty() || !media.stream().allMatch(PhysicalFormat::isAllowedName)) {
            return Exclusion.UNSUPPORTED_FORMAT;
        }
        if (!isUsableImage(imageUrl)) {
            return Exclusion.NO_IMAGE;
        }
        return null;
    }

    static boolean isUsableImage(String url) {
        return url != null && !url.isBlank() && !url.contains(PLACEHOLDER_IMAGE);
    }

    /**
     * 검색 결과의 형식 이름. formats[]가 없으면 평평한 format[]의 첫 값(형식 이름)과 File 여부로 판단.
     * 첫 값이 Box Set이면 평평한 목록에 있는 Vinyl·CD·Cassette 이름도 넣는다 (박스 안의 형식. 정확한 판단은 상세에서 한다)
     */
    private static Set<String> formatNames(SearchItem item) {
        if (item.formats() != null && !item.formats().isEmpty()) {
            return namesOf(item.formats());
        }
        Set<String> names = new LinkedHashSet<>();
        if (item.format() != null && !item.format().isEmpty()) {
            names.add(item.format().get(0));
            if (MediaInfo.isBoxSet(item.format().get(0))) {
                item.format().stream().filter(PhysicalFormat::isAllowedName).forEach(names::add);
            }
            item.format().stream().filter(PhysicalFormat.DIGITAL::equalsIgnoreCase).forEach(names::add);
        }
        return names;
    }

    private static Set<String> namesOf(List<Format> formats) {
        if (formats == null) {
            return Set.of();
        }
        return formats.stream().map(Format::name).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String primaryImage(List<Image> images) {
        if (images == null) {
            return null;
        }
        return images.stream().filter(i -> "primary".equals(i.type()) && isUsableImage(i.uri())).map(Image::uri)
                .findFirst()
                .orElseGet(() -> images.stream().map(Image::uri).filter(DiscogsProductClient::isUsableImage)
                        .findFirst().orElse(null));
    }

    // ---------------- 표시용 값 ----------------

    /** 형식 문자열: 형식마다 이름·설명을 순서대로 (중복 제외). 예: "Vinyl, LP, Limited Edition" */
    static String formatText(List<Format> formats) {
        if (formats == null) {
            return "";
        }
        Set<String> parts = new LinkedHashSet<>();
        for (Format f : formats) {
            if (f.name() != null) {
                parts.add(f.name());
            }
            if (f.descriptions() != null) {
                parts.addAll(f.descriptions());
            }
            if (f.text() != null && !f.text().isBlank()) {
                parts.add(f.text());
            }
        }
        return String.join(", ", parts);
    }

    private static String searchFormatText(SearchItem item) {
        if (item.format() != null && !item.format().isEmpty()) {
            return String.join(", ", new LinkedHashSet<>(item.format()));
        }
        return formatText(item.formats());
    }

    /** 검색 title "아티스트 (2) - 앨범" → "아티스트 - 앨범" (꼬리표는 아티스트 부분에서만 뗀다) */
    static String cleanSearchTitle(String title) {
        if (title == null) {
            return "";
        }
        int separator = title.indexOf(" - ");
        if (separator < 0) {
            return title.trim();
        }
        return stripNameSuffix(title.substring(0, separator)) + title.substring(separator);
    }

    /** 상세: artists[].name(꼬리표 뗌)을 join 값으로 잇고 " - " + title. 아티스트가 없으면 title만 */
    static String releaseName(List<Artist> artists, String title) {
        String album = title == null ? "" : title.trim();
        if (artists == null || artists.isEmpty()) {
            return album;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < artists.size(); i++) {
            Artist artist = artists.get(i);
            sb.append(stripNameSuffix(artist.name() == null ? "" : artist.name()));
            if (i < artists.size() - 1) {
                String join = artist.join() == null ? "" : artist.join().trim();
                sb.append(join.isEmpty() || join.equals(",") ? ", " : " " + join + " ");
            }
        }
        return sb + " - " + album;
    }

    static String stripNameSuffix(String name) {
        return NAME_SUFFIX.matcher(name).replaceAll("").trim();
    }

    // ---------------- 호출·오류 ----------------

    private <T> T call(String operation, Supplier<T> request) {
        if (!properties.hasToken()) {
            log.error("[외부 상품] Discogs 토큰이 비어 있어 {} 요청을 보내지 않았습니다. 환경 변수 DISCOGS_TOKEN을 확인하세요.",
                    operation);
            throw new CustomException(ExternalProductErrorCode.NOT_CONFIGURED);
        }
        if (!rateLimiter.tryAcquire()) {
            log.warn("[외부 상품] Discogs 분당 요청 한도({}회)에 닿아 {} 요청을 보내지 않았습니다.",
                    properties.requestsPerMinute(), operation);
            throw new CustomException(ExternalProductErrorCode.TOO_MANY_REQUESTS);
        }
        T body;
        try {
            body = request.get();
        } catch (RestClientException e) {
            // 연결 실패·타임아웃·응답 해석 실패. e.getMessage()에는 요청 URL이 있어 가장 안쪽 원인만 남긴다
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
            log.warn("[외부 상품] Discogs {} 통신 실패: {}", operation, cause.getClass().getSimpleName());
            throw new CustomException(ExternalProductErrorCode.UPSTREAM_ERROR);
        }
        if (body == null) {
            log.warn("[외부 상품] Discogs {} 응답 본문이 비어 있습니다.", operation);
            throw new CustomException(ExternalProductErrorCode.UPSTREAM_ERROR);
        }
        return body;
    }

    private void authorize(HttpHeaders headers) {
        headers.set(HttpHeaders.AUTHORIZATION, "Discogs token=" + properties.token());
    }

    private static CustomException toException(HttpStatusCode status) {
        int code = status.value();
        if (code == 429) {
            log.warn("[외부 상품] Discogs 요청 한도 초과 응답 (HTTP 429)");
            return new CustomException(ExternalProductErrorCode.TOO_MANY_REQUESTS);
        }
        if (code == 404) {
            return new ExternalProductGoneException(); // EXTERNAL_001, 실제로 없어진 상품
        }
        if (code == 401 || code == 403) {
            log.error("[외부 상품] Discogs 인증 실패 (HTTP {}). DISCOGS_TOKEN 값을 확인하세요.", code);
            return new CustomException(ExternalProductErrorCode.NOT_CONFIGURED);
        }
        log.warn("[외부 상품] Discogs 에러 응답 (HTTP {})", code);
        return new CustomException(ExternalProductErrorCode.UPSTREAM_ERROR);
    }
}
