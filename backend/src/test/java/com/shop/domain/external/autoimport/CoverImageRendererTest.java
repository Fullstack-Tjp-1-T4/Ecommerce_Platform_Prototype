package com.shop.domain.external.autoimport;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.external.client.PhysicalFormat;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CoverImageRendererTest {

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final CoverImageRenderer renderer = new CoverImageRenderer();

    @ParameterizedTest
    @EnumSource(PhysicalFormat.class)
    @DisplayName("형식마다 600×600 PNG를 만들고, 배경색이 형식별 색이다")
    void rendersPng(PhysicalFormat format) throws IOException {
        byte[] png = renderer.render("Cage - Radiohead", format, 1997);

        assertThat(Arrays.copyOf(png, 8)).isEqualTo(PNG_SIGNATURE);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(600);
        assertThat(image.getHeight()).isEqualTo(600);
        assertThat(image.getRGB(2, 2) & 0xFFFFFF).isEqualTo(CoverImageRenderer.background(format).getRGB() & 0xFFFFFF);
    }

    @Test
    @DisplayName("형식별 배경색은 서로 다르다")
    void distinctBackgrounds() {
        assertThat(Arrays.stream(PhysicalFormat.values()).map(CoverImageRenderer::background).distinct())
                .hasSize(PhysicalFormat.values().length);
    }

    @Test
    @DisplayName("아주 긴 이름·한글·일본어·이모지·빈 이름·연도 없음도 실패 없이 그린다")
    void rendersHardText() throws IOException {
        List<String> titles = Arrays.asList("A".repeat(400), "아이유 - 꽃갈피", "宇多田ヒカル - First Love",
                "Artist 🎵 - Album", "", null, "Supercalifragilisticexpialidocious".repeat(5) + " - X");
        for (String title : titles) {
            byte[] png = renderer.render(title, PhysicalFormat.CD, null);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            assertThat(image.getWidth()).isEqualTo(600);
        }
    }

    @Test
    @DisplayName("폰트가 못 그리는 글자는 빼고, 남는 글자가 없으면 Untitled")
    void displayable() {
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, 40);
        assertThat(CoverImageRenderer.displayable(font, "Cage  -\tRadiohead")).isEqualTo("Cage - Radiohead");
        assertThat(CoverImageRenderer.displayable(font, null)).isEmpty();
        // U+10FFFF는 어떤 폰트도 그리지 못하는 비문자
        assertThat(CoverImageRenderer.displayable(font, "􏿿 - Album")).isEqualTo("Album");
    }

    @Test
    @DisplayName("줄바꿈: 넓이 안에서 단어 단위로 나누고, 줄 수를 넘으면 마지막 줄을 …로 끝낸다")
    void wrapsAndEllipsizes() {
        BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        var fm = image.createGraphics().getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, 40));

        List<String> lines = CoverImageRenderer.wrap("word ".repeat(100).trim(), fm, 480, 5);

        assertThat(lines).hasSize(5);
        assertThat(lines).allSatisfy(line -> assertThat(fm.stringWidth(line)).isLessThanOrEqualTo(480));
        assertThat(lines.get(4)).endsWith("…");
        assertThat(CoverImageRenderer.wrap("Short", fm, 480, 5)).containsExactly("Short");
    }

    @Test
    @DisplayName("아래 줄: 형식 대문자 · 연도 (연도 없으면 형식만)")
    void footer() {
        assertThat(CoverImageRenderer.footer(PhysicalFormat.VINYL, 1997)).isEqualTo("VINYL · 1997");
        assertThat(CoverImageRenderer.footer(PhysicalFormat.CASSETTE, null)).isEqualTo("CASSETTE");
    }
}
