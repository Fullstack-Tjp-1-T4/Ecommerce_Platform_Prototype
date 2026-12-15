package com.shop.domain.member.oauth;

import java.util.function.Predicate;

/**
 * 소셜 계정 이름으로 닉네임 만들기. 회원가입 닉네임 규칙(SignupRequest·MemberUpdateRequest)에 맞춘다.
 * - 1~20자 (String 길이 기준, @Size와 같음), 공백만으로 이뤄지면 안 됨
 * - 규칙보다 조금 더 좁게: 글자·숫자와 공백, _ - . 만 남긴다 (이모지·제어 문자 등은 뺀다)
 * - 남은 글자가 없으면 "구글회원"처럼 대체 이름을 쓴다
 * - 이미 있으면 숫자 접미사(2, 3, …)를 붙이고, 붙인 뒤에도 20자를 넘지 않게 앞부분을 줄인다
 */
public final class SocialNickname {

    /** SignupRequest의 닉네임 최대 길이와 같다 */
    public static final int MAX_LENGTH = 20;
    private static final int MAX_SUFFIX = 9999;

    private SocialNickname() {
    }

    /** 규칙에 맞게 다듬은 기본 이름 (1~20자). 쓸 글자가 없으면 fallback */
    public static String base(String raw, String fallback) {
        String cleaned = clean(raw);
        return cleaned.isEmpty() ? fallback : truncate(cleaned, MAX_LENGTH);
    }

    /** 중복되지 않는 닉네임. taken: 이미 쓰는 닉네임이면 true */
    public static String unique(String base, Predicate<String> taken) {
        if (!taken.test(base)) {
            return base;
        }
        for (int n = 2; n <= MAX_SUFFIX; n++) {
            String suffix = String.valueOf(n);
            String candidate = truncate(base, MAX_LENGTH - suffix.length()).strip() + suffix;
            if (!taken.test(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("사용할 수 있는 닉네임을 찾지 못했습니다.");
    }

    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        raw.codePoints().forEach(cp -> {
            if (Character.isLetterOrDigit(cp) || cp == '_' || cp == '-' || cp == '.') {
                sb.appendCodePoint(cp);
            } else if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                sb.append(' ');
            }
        });
        String collapsed = sb.toString().replaceAll(" {2,}", " ").strip();
        // 글자·숫자가 하나도 없으면(예: "___") 쓸 수 없는 이름으로 본다
        return collapsed.codePoints().anyMatch(Character::isLetterOrDigit) ? collapsed : "";
    }

    /** 코드포인트를 자르지 않고 String 길이 maxLength 이하로 줄인다 */
    private static String truncate(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            int size = Character.charCount(cp);
            if (sb.length() + size > maxLength) {
                break;
            }
            sb.appendCodePoint(cp);
            i += size;
        }
        return sb.toString().strip();
    }
}
