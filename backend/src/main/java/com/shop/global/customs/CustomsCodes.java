package com.shop.global.customs;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 개인통관고유부호(P + 숫자 12자리) 다듬기·형식·마스킹.
 * 원문은 응답·로그·toString 어디에도 내보내지 않고, 응답에는 mask() 결과만 쓴다.
 */
public final class CustomsCodes {

    /** 형식 (정규화한 뒤 검사) */
    public static final String REGEX = "^P\\d{12}$";
    public static final String FORMAT_MESSAGE = "개인통관고유부호는 P와 숫자 12자리로 입력해 주세요.";

    private static final Pattern FORMAT = Pattern.compile(REGEX);
    private static final String MASK = "****";
    /** 응답 마스킹: P 뒤 숫자 8자리를 가린다 */
    private static final String MIDDLE_MASK = "********";

    private CustomsCodes() {
    }

    /** 앞뒤 공백 제거, 소문자 p → 대문자. 비었으면 null (입력 안 함) */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = raw.strip();
        return stripped.isEmpty() ? null : stripped.toUpperCase(Locale.ROOT);
    }

    public static boolean isValid(String code) {
        return code != null && FORMAT.matcher(code).matches();
    }

    /** P123456789012 → P********9012 (P + * 8개 + 뒤 4자리만 보인다). 형식이 아니면 전부 가린다 */
    public static String mask(String code) {
        if (code == null) {
            return null;
        }
        return isValid(code) ? "P" + MIDDLE_MASK + code.substring(9) : MASK;
    }
}
