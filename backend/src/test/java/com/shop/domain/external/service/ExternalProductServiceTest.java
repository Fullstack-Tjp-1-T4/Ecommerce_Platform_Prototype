package com.shop.domain.external.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.domain.external.client.ExternalProductClient;
import com.shop.domain.external.client.PhysicalFormat;
import com.shop.domain.external.client.RequestRateLimiter;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.dto.ExternalProductSearchResult;
import com.shop.domain.external.exception.ExternalProductErrorCode;
import com.shop.global.exception.CommonErrorCode;
import com.shop.global.exception.CustomException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 외부 상품 서비스: 소스 선택·입력 검사·상세 캐시·분당 제한기 */
class ExternalProductServiceTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-11T00:00:00Z"));
    private final FakeClient fake = new FakeClient();

    @Test
    @DisplayName("상세는 10분 동안 캐시하고, 10분이 지나면 다시 부른다")
    void detailCache() {
        ExternalProductService service = service("discogs");

        service.getDetail("1");
        service.getDetail("1");
        clock.advance(Duration.ofMinutes(9));
        service.getDetail("1");
        assertThat(fake.detailCalls).isEqualTo(1);

        clock.advance(Duration.ofMinutes(1));
        service.getDetail("1");
        service.getDetail("2");
        assertThat(fake.detailCalls).isEqualTo(3);
    }

    @Test
    @DisplayName("실패한 상세는 캐시하지 않는다")
    void failureNotCached() {
        ExternalProductService service = service("discogs");
        fake.fail = true;
        assertThatThrownBy(() -> service.getDetail("1")).isInstanceOf(CustomException.class);
        fake.fail = false;
        service.getDetail("1");
        assertThat(fake.detailCalls).isEqualTo(2);
    }

    @Test
    @DisplayName("형식은 Vinyl·CD·Cassette만(대소문자 무시, 비우면 Vinyl), 검색어·페이지 범위를 확인한다")
    void validation() {
        ExternalProductService service = service("DISCOGS");

        service.search(" radiohead ", null, 0);
        assertThat(fake.lastFormat).isEqualTo(PhysicalFormat.VINYL);
        assertThat(fake.lastKeyword).isEqualTo("radiohead");
        service.search("x", "cassette", 0);
        assertThat(fake.lastFormat).isEqualTo(PhysicalFormat.CASSETTE);

        assertCode(() -> service.search("x", "File", 0), CommonErrorCode.INVALID_INPUT);
        assertCode(() -> service.search("x", "DVD", 0), CommonErrorCode.INVALID_INPUT);
        assertCode(() -> service.search(" ", null, 0), CommonErrorCode.INVALID_INPUT);
        assertCode(() -> service.search("a".repeat(101), null, 0), CommonErrorCode.INVALID_INPUT);
        assertCode(() -> service.search("x", null, -1), CommonErrorCode.INVALID_INPUT);
        assertCode(() -> service.search("x", null, 200), CommonErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("EXTERNAL_PRODUCT_SOURCE에 맞는 클라이언트가 없으면 EXTERNAL_004")
    void unknownSource() {
        ExternalProductService service = service("ebay");
        assertCode(() -> service.search("x", null, 0), ExternalProductErrorCode.NOT_CONFIGURED);
        assertCode(() -> service.getDetail("1"), ExternalProductErrorCode.NOT_CONFIGURED);
    }

    @Test
    @DisplayName("분당 제한기: 1분에 N번까지만 허용하고, 1분이 지나면 다시 허용한다")
    void rateLimiter() {
        RequestRateLimiter limiter = new RequestRateLimiter(2, Duration.ofMinutes(1), clock);
        assertThat(limiter.tryAcquire()).isTrue();
        assertThat(limiter.tryAcquire()).isTrue();
        assertThat(limiter.tryAcquire()).isFalse();
        clock.advance(Duration.ofSeconds(60));
        assertThat(limiter.tryAcquire()).isTrue();
    }

    private ExternalProductService service(String source) {
        return new ExternalProductService(List.of(fake),
                new ExternalProductProperties(source, Duration.ofMinutes(10), 500),
                org.mockito.Mockito.mock(com.shop.domain.external.repository.ExternalProductLinkRepository.class), clock);
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                   com.shop.global.exception.ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CustomException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    static class FakeClient implements ExternalProductClient {
        int detailCalls;
        boolean fail;
        String lastKeyword;
        PhysicalFormat lastFormat;

        @Override
        public String source() {
            return "discogs";
        }

        @Override
        public ExternalProductSearchResult search(String keyword, PhysicalFormat format, int page) {
            lastKeyword = keyword;
            lastFormat = format;
            return new ExternalProductSearchResult("discogs", List.of(), page, 20, 0, false, 0);
        }

        @Override
        public ExternalProductDetail getDetail(String externalId) {
            detailCalls++;
            if (fail) {
                throw new CustomException(ExternalProductErrorCode.UPSTREAM_ERROR);
            }
            return new ExternalProductDetail("discogs", externalId, "A - B", "img", List.of("img"), "US", "미국",
                    "Vinyl", null, null, null, null, List.of(), null, false, null);
        }
    }

    static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
