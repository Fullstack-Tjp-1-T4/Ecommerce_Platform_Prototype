package com.shop.global.log;

import java.util.regex.Pattern;

/**
 * 로그에 남으면 안 되는 값을 가린다. logback 출력 단계(MaskingMessageConverter·MaskingThrowableConverter)에서
 * 모든 로그 메시지와 스택 트레이스에 적용되고, 코드에서 직접 가려 쓸 때도(LogMasking.email) 쓴다.
 *
 * 가리는 형태
 * - password=abc, "password":"abc", password: abc → ****
 *   (이름이 password·token·secret으로 끝나는 키(client_secret 등), authorization)
 * - Bearer eyJ... → Bearer ****, JWT 모양 문자열(eyJ로 시작하고 점 두 개) → ****
 * - 이메일 user1@test.com → u***@test.com (도메인은 원인 파악용으로 남긴다)
 * - 휴대폰 번호 010-1234-5678 → 010-****-5678, 01012345678 → 010****5678
 * - MySQL 중복 오류 값 Duplicate entry 'abc' for key … → Duplicate entry '****' for key …
 *   (UNIQUE 위반 메시지에 이메일·닉네임 같은 입력값이 그대로 들어간다)
 * - 개인통관고유부호 P123456789012 → P**** (키 이름과 상관없이 본문 어디에 있어도. 소문자 p도)
 */
public final class LogMasking {

    static final String MASK = "****";

    private static final Pattern KEY_VALUE = Pattern.compile(
            "(?i)(\"?\\b(?:\\w*password|\\w*token|\\w*secret|authorization)\"?\\s*[:=]\\s*\"?)(?:bearer\\s+)?[^\\s\",}&]+");
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9\\-_.=+/]+");
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+");
    private static final Pattern DUPLICATE_ENTRY = Pattern.compile("(?i)(Duplicate entry ')(?:[^']|'')*(')");
    /** 첫 글자만 남기고 @ 앞을 가린다. 이미 가린 값(u***@…)은 다시 바뀌지 않는다 */
    private static final Pattern EMAIL = Pattern.compile(
            "(?<![A-Za-z0-9._%+-])([A-Za-z0-9])[A-Za-z0-9._%+-]*(@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,})");
    /** 휴대폰 번호 (앞뒤에 숫자가 붙어 있으면 주문 번호·시각 같은 다른 숫자라 건드리지 않는다) */
    /** 개인통관고유부호 (P + 숫자 12자리). 앞에 영문·숫자가 붙거나 뒤에 숫자가 더 이어지면 다른 값이라 건드리지 않는다 */
    private static final Pattern CUSTOMS_CODE = Pattern.compile("(?<![A-Za-z0-9])[Pp]\\d{12}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(01[016789])(-?)\\d{3,4}(-?)(\\d{4})(?!\\d)");

    private LogMasking() {
    }

    /** 로그 문자열 전체에서 가릴 값을 모두 가린다 */
    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = KEY_VALUE.matcher(text).replaceAll("$1" + MASK);
        masked = BEARER.matcher(masked).replaceAll("$1" + MASK);
        masked = JWT.matcher(masked).replaceAll(MASK);
        masked = DUPLICATE_ENTRY.matcher(masked).replaceAll("$1" + MASK + "$2");
        masked = EMAIL.matcher(masked).replaceAll("$1***$2");
        // 휴대폰 번호보다 먼저 (통관부호 안의 숫자가 휴대폰 번호로 잘못 가려지지 않게)
        masked = CUSTOMS_CODE.matcher(masked).replaceAll("P" + MASK);
        return PHONE.matcher(masked).replaceAll("$1$2" + MASK + "$3$4");
    }

    /** 로그에 쓸 이메일. 예: admin@shop.com → a***@shop.com */
    public static String email(String email) {
        return email == null ? null : EMAIL.matcher(email).replaceAll("$1***$2");
    }
}
