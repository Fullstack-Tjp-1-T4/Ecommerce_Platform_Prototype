package com.shop.domain.external.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 고정 길이 구간(예: 1분) 안의 요청 수를 세는 간단한 제한기. 한도에 닿으면 기다리지 않고 false를 돌려준다.
 * (요청 스레드를 붙잡지 않기 위해서. 호출한 쪽은 429로 응답한다)
 * 서버 한 대 안에서만 센다. 같은 토큰을 여러 서버(로컬·EC2)가 함께 쓰면 외부 API의 429로 한 번 더 막힌다.
 */
public class RequestRateLimiter {

    private final int maxRequests;
    private final Duration window;
    private final Clock clock;
    private final Deque<Instant> history = new ArrayDeque<>();

    public RequestRateLimiter(int maxRequests, Duration window, Clock clock) {
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
    }

    public synchronized boolean tryAcquire() {
        Instant now = clock.instant();
        Instant windowStart = now.minus(window);
        while (!history.isEmpty() && !history.peekFirst().isAfter(windowStart)) {
            history.pollFirst();
        }
        if (history.size() >= maxRequests) {
            return false;
        }
        history.addLast(now);
        return true;
    }
}
