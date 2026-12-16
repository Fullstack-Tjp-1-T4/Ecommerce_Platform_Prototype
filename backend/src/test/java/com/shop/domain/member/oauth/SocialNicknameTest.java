package com.shop.domain.member.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SocialNicknameTest {

    @Test
    @DisplayName("글자·숫자·공백·_-. 만 남기고, 쓸 글자가 없으면 대체 이름")
    void base() {
        assertThat(SocialNickname.base("홍길동", "구글회원")).isEqualTo("홍길동");
        assertThat(SocialNickname.base("  Kim   Min-su  ", "구글회원")).isEqualTo("Kim Min-su");
        assertThat(SocialNickname.base("별🌟님<script>", "구글회원")).isEqualTo("별님script");
        assertThat(SocialNickname.base("🌟🌟", "구글회원")).isEqualTo("구글회원");
        assertThat(SocialNickname.base("___", "구글회원")).isEqualTo("구글회원");
        assertThat(SocialNickname.base(null, "구글회원")).isEqualTo("구글회원");
        assertThat(SocialNickname.base("   ", "구글회원")).isEqualTo("구글회원");
    }

    @Test
    @DisplayName("20자를 넘으면 자르고, 앞뒤 공백 없이 1~20자")
    void truncate() {
        String name = SocialNickname.base("Abcdefghij Klmnopqrst Uvwxyz", "구글회원");
        assertThat(name).hasSizeLessThanOrEqualTo(SocialNickname.MAX_LENGTH).isEqualTo("Abcdefghij Klmnopqrs");
        assertThat(SocialNickname.base("가나다라마바사아자차카타파하가나다라마 바", "구글회원")).isEqualTo("가나다라마바사아자차카타파하가나다라마");
    }

    @Test
    @DisplayName("중복이면 숫자 접미사, 붙인 뒤에도 20자 이하")
    void unique() {
        assertThat(SocialNickname.unique("홍길동", Set.of()::contains)).isEqualTo("홍길동");
        assertThat(SocialNickname.unique("홍길동", Set.of("홍길동", "홍길동2")::contains)).isEqualTo("홍길동3");
        String full = "가나다라마바사아자차카타파하가나다라마바"; // 20자
        String unique = SocialNickname.unique(full, Set.of(full)::contains);
        assertThat(unique).isEqualTo("가나다라마바사아자차카타파하가나다라마2").hasSize(20);
        // 자른 끝이 공백이면 공백 없이 접미사를 붙인다 (18글자 + 공백 + s = 20자 → 19자로 자르면 끝이 공백)
        String spaced = "Abcdefghijklmnopqr s";
        assertThat(SocialNickname.unique(spaced, Set.of(spaced)::contains)).isEqualTo("Abcdefghijklmnopqr2");
    }
}
