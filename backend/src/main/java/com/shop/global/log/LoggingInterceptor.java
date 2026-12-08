package com.shop.global.log;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** 요청·응답 로그: [REQ] METHOD URI / [RES] METHOD URI -> status (ms) */
@Slf4j
@Component
public class LoggingInterceptor implements HandlerInterceptor {

    private static final String START_TIME = "logStartTime";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START_TIME, System.currentTimeMillis());
        log.info("[REQ] {} {}", request.getMethod(), request.getRequestURI());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception ex) {
        Object start = request.getAttribute(START_TIME);
        long elapsed = start instanceof Long startTime ? System.currentTimeMillis() - startTime : -1;
        log.info("[RES] {} {} -> {} ({}ms)", request.getMethod(), request.getRequestURI(),
                response.getStatus(), elapsed);
    }
}
