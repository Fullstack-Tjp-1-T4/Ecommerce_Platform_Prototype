package com.shop.domain.external.client.discogs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.shop.domain.external.client.PhysicalFormat;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.dto.ExternalProductSummary;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.domain.product.entity.ReleaseFormat;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import com.shop.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Discogs API 호출·거르기 확인 (실제 Discogs 대신 MockRestServiceServer. 토큰은 가짜 값) */
class DiscogsProductClientTest {

    private static final String TOKEN = "dummy-discogs-token";
    private static final String BASE_URL = "https://api.discogs.com";
    private static final String USER_AGENT = "Team4GroupBuy/1.0 +https://team4-shop.duckdns.org";
    private static final String IMG = "https://i.discogs.com/cover.jpg";

    private MockRestServiceServer server;

    @Test
    @DisplayName("검색: 토큰·User-Agent 헤더와 format·type·page(1부터) 조건을 보내고, \"아티스트 - 앨범\"·한글 원산지·형식 문자열로 바꾼다")
    void search() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE_URL + "/database/search")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Discogs token=" + TOKEN))
                .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
                .andExpect(queryParam("q", "radiohead"))
                .andExpect(queryParam("type", "release"))
                .andExpect(queryParam("format", "CD"))
                .andExpect(queryParam("page", "2"))
                .andExpect(queryParam("per_page", "20"))
                .andRespond(json(searchBody(
                        item(1, "Cage (2) - Radiohead", "US", IMG, "[\"Vinyl\",\"LP\",\"Limited Edition\"]",
                                "[{\"name\":\"Vinyl\",\"qty\":\"1\",\"descriptions\":[\"LP\",\"Limited Edition\"]}]"),
                        item(2, "Radiohead - OK Computer", "Japan", IMG, "[\"CD\",\"Album\"]",
                                "[{\"name\":\"CD\",\"qty\":\"1\",\"descriptions\":[\"Album\"]}]"), 5)));

        ExternalProductSearchResult result = client.search("radiohead", PhysicalFormat.CD, 1);

        assertThat(result.source()).isEqualTo("discogs");
        assertThat(result.content()).hasSize(2);
        ExternalProductSummary first = result.content().get(0);
        assertThat(first.externalId()).isEqualTo("1");
        assertThat(first.name()).isEqualTo("Cage - Radiohead");
        assertThat(first.imageUrl()).isEqualTo(IMG);
        assertThat(first.country()).isEqualTo("US");
        assertThat(first.originCountry()).isEqualTo("미국");
        assertThat(first.format()).isEqualTo("Vinyl, LP, Limited Edition");
        assertThat(result.content().get(1).originCountry()).isEqualTo("일본");
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.totalPages()).isEqualTo(5);
        assertThat(result.hasNext()).isTrue();
        assertThat(result.excludedCount()).isZero();
        server.verify();
    }

    @Test
    @DisplayName("검색: File(디지털)이 하나라도 있거나 Vinyl·CD·Cassette 밖의 형식이면 뺀다")
    void searchExcludesDigitalAndUnsupported() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE_URL + "/database/search")))
                .andRespond(json(searchBody(
                        item(1, "A - Vinyl Only", "UK", IMG, "[\"Vinyl\",\"LP\"]", "[{\"name\":\"Vinyl\"}]"),
                        item(2, "B - Digital", "UK", IMG, "[\"File\",\"MP3\"]", "[{\"name\":\"File\"}]"),
                        item(3, "C - Vinyl + Download", "UK", IMG, "[\"Vinyl\",\"File\"]",
                                "[{\"name\":\"Vinyl\"},{\"name\":\"File\"}]"),
                        item(4, "D - DVD", "UK", IMG, "[\"DVD\"]", "[{\"name\":\"DVD\"}]"),
                        item(5, "E - Vinyl + CD", "Germany", IMG, "[\"Vinyl\",\"CD\"]",
                                "[{\"name\":\"Vinyl\"},{\"name\":\"CD\"}]"), 1)));

        ExternalProductSearchResult result = client.search("x", PhysicalFormat.VINYL, 0);

        assertThat(result.content()).extracting(ExternalProductSummary::externalId).containsExactly("1", "5");
        assertThat(result.excludedCount()).isEqualTo(3);
        assertThat(result.hasNext()).isFalse();
        assertThat(result.content().get(1).originCountry()).isEqualTo("독일");
    }

    @Test
    @DisplayName("검색: 이미지가 비었거나 spacer.gif(자리표시)면 뺀다. 매핑에 없는 국가는 원문 그대로")
    void searchExcludesNoImage() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE_URL + "/database/search")))
                .andRespond(json(searchBody(
                        item(1, "A - Empty", "US", "", "[\"Vinyl\"]", "[{\"name\":\"Vinyl\"}]"),
                        item(2, "B - Spacer", "US", "https://st.discogs.com/images/spacer.gif", "[\"Vinyl\"]",
                                "[{\"name\":\"Vinyl\"}]"),
                        item(3, "C - Null", "US", null, "[\"Vinyl\"]", "[{\"name\":\"Vinyl\"}]"),
                        item(4, "D - Ok", "Belgium", IMG, "[\"Vinyl\"]", "[{\"name\":\"Vinyl\"}]"), 1)));

        ExternalProductSearchResult result = client.search("x", PhysicalFormat.VINYL, 0);

        assertThat(result.content()).extracting(ExternalProductSummary::externalId).containsExactly("4");
        assertThat(result.content().get(0).originCountry()).isEqualTo("Belgium");
        assertThat(result.excludedCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("상세: artists[].name(꼬리표 뗌)+title, 대표 이미지 먼저, 참고 가격(USD)·매물 수·무게·연도·레이블·웹 주소")
    void detail() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(BASE_URL + "/releases/104277"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Discogs token=" + TOKEN))
                .andRespond(json("""
                        {"id":104277,"title":"Radiohead","country":"US","year":1997,
                         "artists":[{"name":"Cage (2)","join":"&"},{"name":"Other Artist","join":""}],
                         "formats":[{"name":"Vinyl","qty":"1","descriptions":["12\\"","Limited Edition"]}],
                         "images":[{"type":"secondary","uri":"https://i.discogs.com/back.jpg"},
                                   {"type":"primary","uri":"https://i.discogs.com/front.jpg"}],
                         "labels":[{"name":"Fondle 'Em Records"},{"name":"Fondle 'Em Records"}],
                         "lowest_price":20.78,"num_for_sale":17,"estimated_weight":230,
                         "uri":"https://www.discogs.com/release/104277-Cage-Radiohead","notes":"ignored"}
                        """));

        ExternalProductDetail detail = client.getDetail("104277");

        assertThat(detail.externalId()).isEqualTo("104277");
        assertThat(detail.name()).isEqualTo("Cage & Other Artist - Radiohead");
        assertThat(detail.imageUrl()).isEqualTo("https://i.discogs.com/front.jpg");
        assertThat(detail.imageUrls()).containsExactly("https://i.discogs.com/front.jpg", "https://i.discogs.com/back.jpg");
        assertThat(detail.originCountry()).isEqualTo("미국");
        assertThat(detail.format()).isEqualTo("Vinyl, 12\", Limited Edition");
        assertThat(detail.referencePriceUsd()).isEqualByComparingTo(new BigDecimal("20.78"));
        assertThat(detail.numForSale()).isEqualTo(17);
        assertThat(detail.estimatedWeightGrams()).isEqualTo(230);
        assertThat(detail.releaseYear()).isEqualTo(1997);
        assertThat(detail.labels()).containsExactly("Fondle 'Em Records");
        assertThat(detail.sourceUrl()).isEqualTo("https://www.discogs.com/release/104277-Cage-Radiohead");
    }

    @Test
    @DisplayName("상세: 매물이 없으면 참고 가격 null, 연도 0이면 null")
    void detailWithoutPrice() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(BASE_URL + "/releases/7"))
                .andRespond(json("""
                        {"id":7,"title":"T","country":"Japan","year":0,"artists":[{"name":"A"}],
                         "formats":[{"name":"Cassette"}],"images":[{"type":"primary","uri":"https://i.discogs.com/a.jpg"}],
                         "lowest_price":null,"num_for_sale":0}
                        """));

        ExternalProductDetail detail = client.getDetail("7");

        assertThat(detail.name()).isEqualTo("A - T");
        assertThat(detail.referencePriceUsd()).isNull();
        assertThat(detail.numForSale()).isZero();
        assertThat(detail.releaseYear()).isNull();
        assertThat(detail.labels()).isEmpty();
    }

    @Test
    @DisplayName("상세: 디지털이 섞였거나 이미지가 없으면 EXTERNAL_001(404)")
    void detailExcluded() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(BASE_URL + "/releases/1"))
                .andRespond(json("""
                        {"id":1,"title":"T","formats":[{"name":"CD"},{"name":"File"}],
                         "images":[{"type":"primary","uri":"https://i.discogs.com/a.jpg"}]}
                        """));
        server.expect(requestTo(BASE_URL + "/releases/2"))
                .andRespond(json("""
                        {"id":2,"title":"T","formats":[{"name":"CD"}],"images":[]}
                        """));

        assertError(() -> client.getDetail("1"), ExternalProductErrorCode.NOT_FOUND);
        assertError(() -> client.getDetail("2"), ExternalProductErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("갱신용 상세: 실제 404만 ExternalProductGoneException, 이미지 없음·디지털은 거르지 않고 돌려준다. 미리보기 상세의 거르기는 Gone이 아니다")
    void detailForRefresh() {
        DiscogsProductClient client = client(TOKEN, 60);
        String noImageDigital = """
                {"id":5,"title":"Album","country":"UK","year":2001,
                 "artists":[{"name":"Artist (2)","join":""}],
                 "formats":[{"name":"File","descriptions":["MP3"]}],
                 "images":[],"labels":[{"name":"L"}],"uri":"https://www.discogs.com/release/5"}
                """;
        server.expect(requestTo(BASE_URL + "/releases/5")).andRespond(json(noImageDigital));
        server.expect(requestTo(BASE_URL + "/releases/5")).andRespond(json(noImageDigital));
        server.expect(requestTo(BASE_URL + "/releases/9")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        ExternalProductDetail detail = client.getDetailForRefresh("5");
        assertThat(detail.name()).isEqualTo("Artist - Album");
        assertThat(detail.imageUrl()).isNull();
        assertThat(detail.imageUrls()).isEmpty();
        assertThatThrownBy(() -> client.getDetail("5"))
                .isInstanceOf(CustomException.class)
                .isNotInstanceOf(com.shop.domain.external.exception.ExternalProductGoneException.class);
        assertThatThrownBy(() -> client.getDetailForRefresh("9"))
                .isInstanceOf(com.shop.domain.external.exception.ExternalProductGoneException.class)
                .satisfies(e -> assertThat(((CustomException) e).getErrorCode())
                        .isEqualTo(ExternalProductErrorCode.NOT_FOUND));
        server.verify();
    }

    @Test
    @DisplayName("Discogs 429 → EXTERNAL_002, 404 → EXTERNAL_001, 401 → EXTERNAL_004, 5xx → EXTERNAL_003")
    void errorStatuses() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE_URL + "/database/search")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"You are making requests too quickly.\"}"));
        server.expect(requestTo(BASE_URL + "/releases/9")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(BASE_URL + "/releases/10")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo(BASE_URL + "/releases/11")).andRespond(withServerError());

        assertError(() -> client.search("x", PhysicalFormat.VINYL, 0), ExternalProductErrorCode.TOO_MANY_REQUESTS);
        assertError(() -> client.getDetail("9"), ExternalProductErrorCode.NOT_FOUND);
        assertError(() -> client.getDetail("10"), ExternalProductErrorCode.NOT_CONFIGURED);
        assertError(() -> client.getDetail("11"), ExternalProductErrorCode.UPSTREAM_ERROR);
        server.verify();
    }

    @Test
    @DisplayName("타임아웃 → EXTERNAL_003. 메시지에 토큰·URL이 없다")
    void timeout() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(BASE_URL + "/releases/5"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.getDetail("5"))
                .isInstanceOfSatisfying(CustomException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ExternalProductErrorCode.UPSTREAM_ERROR);
                    assertThat(e.getMessage()).doesNotContain(TOKEN).doesNotContain("discogs.com");
                });
    }

    @Test
    @DisplayName("분당 한도에 닿으면 Discogs를 부르지 않고 EXTERNAL_002")
    void localRateLimit() {
        DiscogsProductClient client = client(TOKEN, 1);
        server.expect(requestTo(BASE_URL + "/releases/7"))
                .andRespond(json("{\"id\":7,\"title\":\"T\",\"formats\":[{\"name\":\"CD\"}],"
                        + "\"images\":[{\"type\":\"primary\",\"uri\":\"https://i.discogs.com/a.jpg\"}]}"));

        client.getDetail("7");
        assertError(() -> client.getDetail("8"), ExternalProductErrorCode.TOO_MANY_REQUESTS);
        server.verify(); // /releases/8은 보내지 않았다
    }

    @Test
    @DisplayName("토큰이 비어 있으면 요청을 보내지 않고 EXTERNAL_004, 숫자가 아닌 ID는 COMMON_001")
    void notConfiguredAndInvalidId() {
        DiscogsProductClient noToken = client("", 60);
        server.expect(never(), requestTo(org.hamcrest.Matchers.startsWith(BASE_URL)));

        assertError(() -> noToken.search("x", PhysicalFormat.VINYL, 0), ExternalProductErrorCode.NOT_CONFIGURED);
        assertError(() -> noToken.getDetail("abc"), CommonErrorCode.INVALID_INPUT);
        server.verify();
    }

    @Test
    @DisplayName("이름 정리: 아티스트 부분의 \"(2)\"만 떼고 앨범명의 괄호는 남긴다")
    void nameCleanup() {
        assertThat(DiscogsProductClient.cleanSearchTitle("Cage (2) & Mike (13) - Hits (2)"))
                .isEqualTo("Cage & Mike - Hits (2)");
        assertThat(DiscogsProductClient.cleanSearchTitle("No Separator")).isEqualTo("No Separator");
        assertThat(DiscogsProductClient.stripNameSuffix("Prince (3)")).isEqualTo("Prince");
    }

    // ---------------- 도우미 ----------------

    private DiscogsProductClient client(String token, int perMinute) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        DiscogsProperties properties = new DiscogsProperties(token, BASE_URL, USER_AGENT,
                Duration.ofSeconds(3), Duration.ofSeconds(5), 20, perMinute);
        return new DiscogsProductClient(builder, properties,
                new RequestRateLimiter(perMinute, Duration.ofMinutes(1), Clock.systemUTC()));
    }

    @Test
    @DisplayName("상세: 형식 목록에 이름·장수(qty)·설명·자유 입력 설명(text)을 담는다. qty가 없거나 숫자가 아니면 1")
    void detailFormats() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(BASE_URL + "/releases/55"))
                .andRespond(json("""
                        {"id":55,"title":"T","artists":[{"name":"A"}],
                         "formats":[{"name":"Vinyl","qty":"2","descriptions":["LP","Limited Edition"],"text":"Red Marbled"},
                                    {"name":"CD","qty":"x"},{"name":"Cassette"}],
                         "images":[{"type":"primary","uri":"https://i.discogs.com/a.jpg"}]}
                        """));

        ExternalProductDetail detail = client.getDetail("55");

        assertThat(detail.formats()).containsExactly(
                new ReleaseFormat("Vinyl", 2, List.of("LP", "Limited Edition"), "Red Marbled"),
                new ReleaseFormat("CD", 1, List.of(), null),
                new ReleaseFormat("Cassette", 1, List.of(), null));
        assertThat(detail.format()).isEqualTo("Vinyl, LP, Limited Edition, Red Marbled, CD, Cassette");
    }

    @Test
    @DisplayName("상세: Box Set은 Vinyl·CD·Cassette와 함께 있을 때만 통과. Box Set만 있거나 DVD·File이 섞이면 EXTERNAL_001")
    void detailBoxSetRule() {
        DiscogsProductClient client = client(TOKEN, 60);
        String image = "\"images\":[{\"type\":\"primary\",\"uri\":\"https://i.discogs.com/a.jpg\"}]";
        server.expect(requestTo(BASE_URL + "/releases/61")).andRespond(json("""
                {"id":61,"title":"T","formats":[{"name":"Box Set","qty":"1","descriptions":["Limited Edition"]},
                 {"name":"Vinyl","qty":"4","descriptions":["LP"]}],%s}
                """.formatted(image)));
        server.expect(requestTo(BASE_URL + "/releases/62")).andRespond(json("""
                {"id":62,"title":"T","formats":[{"name":"Box Set"}],%s}
                """.formatted(image)));
        server.expect(requestTo(BASE_URL + "/releases/63")).andRespond(json("""
                {"id":63,"title":"T","formats":[{"name":"Box Set"},{"name":"CD"},{"name":"DVD"}],%s}
                """.formatted(image)));
        server.expect(requestTo(BASE_URL + "/releases/64")).andRespond(json("""
                {"id":64,"title":"T","formats":[{"name":"Box Set"},{"name":"Vinyl"},{"name":"File"}],%s}
                """.formatted(image)));

        ExternalProductDetail box = client.getDetail("61");
        assertThat(box.formats()).extracting(ReleaseFormat::name).containsExactly("Box Set", "Vinyl");
        assertThat(box.formats().get(1).quantity()).isEqualTo(4);

        assertError(() -> client.getDetail("62"), ExternalProductErrorCode.NOT_FOUND);
        assertError(() -> client.getDetail("63"), ExternalProductErrorCode.NOT_FOUND);
        assertError(() -> client.getDetail("64"), ExternalProductErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("검색: Box Set + Vinyl·CD·Cassette는 통과, Box Set만·Box Set + DVD·Box Set + File은 뺀다 (formats[]·평평한 format[] 모두)")
    void searchBoxSetRule() {
        DiscogsProductClient client = client(TOKEN, 60);
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE_URL + "/database/search")))
                .andRespond(json(searchBody(
                        item(1, "A - Box + Vinyl", "UK", IMG, "[\"Box Set\",\"Vinyl\",\"LP\"]",
                                "[{\"name\":\"Box Set\"},{\"name\":\"Vinyl\"}]"),
                        item(2, "B - Box only", "UK", IMG, "[\"Box Set\"]", "[{\"name\":\"Box Set\"}]"),
                        item(3, "C - Box + DVD", "UK", IMG, "[\"Box Set\",\"CD\",\"DVD\"]",
                                "[{\"name\":\"Box Set\"},{\"name\":\"CD\"},{\"name\":\"DVD\"}]"),
                        item(4, "D - Box + File", "UK", IMG, "[\"Box Set\",\"Vinyl\",\"File\"]",
                                "[{\"name\":\"Box Set\"},{\"name\":\"Vinyl\"},{\"name\":\"File\"}]"),
                        item(5, "E - Flat Box + CD", "UK", IMG, "[\"Box Set\",\"Compilation\",\"CD\",\"Album\"]",
                                "[]"),
                        item(6, "F - Flat Box only", "UK", IMG, "[\"Box Set\",\"Compilation\"]", "[]"), 1)));

        ExternalProductSearchResult result = client.search("x", PhysicalFormat.VINYL, 0);

        assertThat(result.content()).extracting(ExternalProductSummary::externalId).containsExactly("1", "5");
        assertThat(result.excludedCount()).isEqualTo(4);
    }

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    /** searchBody(item1, item2, ..., 전체 페이지 수) */
    private static String searchBody(Object... itemsThenPages) {
        int pages = (Integer) itemsThenPages[itemsThenPages.length - 1];
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < itemsThenPages.length - 1; i++) {
            items.append(i == 0 ? "" : ",").append(itemsThenPages[i]);
        }
        return "{\"pagination\":{\"page\":1,\"pages\":" + pages + ",\"per_page\":20,\"items\":100},"
                + "\"results\":[" + items + "]}";
    }

    private static String item(long id, String title, String country, String cover, String format, String formats) {
        String coverJson = cover == null ? "null" : "\"" + cover + "\"";
        return "{\"id\":" + id + ",\"title\":\"" + title + "\",\"country\":\"" + country + "\",\"cover_image\":"
                + coverJson + ",\"thumb\":\"\",\"format\":" + format + ",\"formats\":" + formats
                + ",\"type\":\"release\"}";
    }


    private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CustomException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
