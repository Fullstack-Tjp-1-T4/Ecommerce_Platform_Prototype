package com.shop.global.log;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.regex.Pattern;

/**
 * 로그 메시지에 비밀번호·토큰이 섞여 들어가도 값을 **** 로 가린다. (logback-spring.xml의 %maskedMsg)
 * 지금 코드는 이런 값을 로그에 쓰지 않지만, 실수로 요청 DTO나 헤더를 통째로 로그에 남겨도 새지 않게 한 번 더 막는다.
 *
 * 가리는 형태
 * - password=abc, "password":"abc", password: abc
 *   (이름이 password·token으로 끝나는 키, secret, authorization)
 * - Bearer eyJ...
 * - JWT 모양 문자열 (eyJ로 시작하고 점 두 개)
 */
public class MaskingMessageConverter extends MessageConverter {

    static final String MASK = "****";

    private static final Pattern KEY_VALUE = Pattern.compile(
            "(?i)(\"?\\b(?:\\w*password|\\w*token|secret|authorization)\"?\\s*[:=]\\s*\"?)(?:bearer\\s+)?[^\\s\",}&]+");
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9\\-_.=+/]+");
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+");

    @Override
    public String convert(ILoggingEvent event) {
        return mask(super.convert(event));
    }

    static String mask(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        String masked = KEY_VALUE.matcher(message).replaceAll("$1" + MASK);
        masked = BEARER.matcher(masked).replaceAll("$1" + MASK);
        return JWT.matcher(masked).replaceAll(MASK);
    }
}
