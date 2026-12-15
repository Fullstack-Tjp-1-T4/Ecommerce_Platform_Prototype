package com.shop.domain.external.autoimport;

import com.shop.domain.external.client.PhysicalFormat;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * 자동 등록 상품의 커버 이미지(600×600 PNG)를 직접 그린다.
 * Discogs 이미지는 Restricted Data라 쓰지 않는다 (docs/external-product-guide.md 2장).
 * <p>
 * 형식별 배경색, 가운데 "아티스트 - 앨범"(줄바꿈, 넘치면 말줄임), 아래 "형식 · 연도".
 * 서버에 한글·일본어 폰트가 없을 수 있어 기본 폰트(SansSerif)로 그리고, 그 폰트로 그릴 수 없는 글자는 뺀다.
 */
@Component
public class CoverImageRenderer {

    public static final int SIZE = 600;
    static final int PADDING = 60;
    static final int MAX_TITLE_LINES = 5;
    static final String FALLBACK_TITLE = "Untitled";

    private static final Color TEXT = new Color(0xF5, 0xF5, 0xF5);
    private static final Color SUB_TEXT = new Color(0xE0, 0xE0, 0xE0);

    static {
        // 화면 없는 서버에서도 그리기 (스프링 부트도 기본으로 켠다)
        if (System.getProperty("java.awt.headless") == null) {
            System.setProperty("java.awt.headless", "true");
        }
    }

    public byte[] render(String title, PhysicalFormat format, Integer releaseYear) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            drawBackground(g, format);

            Font titleFont = new Font(Font.SANS_SERIF, Font.BOLD, 40);
            String safeTitle = displayable(titleFont, title);
            if (safeTitle.isEmpty()) {
                safeTitle = FALLBACK_TITLE;
            }
            g.setFont(titleFont);
            g.setColor(TEXT);
            List<String> lines = wrap(safeTitle, g.getFontMetrics(), SIZE - PADDING * 2, MAX_TITLE_LINES);
            FontMetrics fm = g.getFontMetrics();
            int lineHeight = fm.getHeight();
            int y = (SIZE - lineHeight * lines.size()) / 2 + fm.getAscent() - 20;
            for (String line : lines) {
                g.drawString(line, (SIZE - fm.stringWidth(line)) / 2, y);
                y += lineHeight;
            }

            Font footerFont = new Font(Font.SANS_SERIF, Font.PLAIN, 26);
            g.setFont(footerFont);
            g.setColor(SUB_TEXT);
            String footer = displayable(footerFont, footer(format, releaseYear));
            FontMetrics footerMetrics = g.getFontMetrics();
            g.drawString(footer, (SIZE - footerMetrics.stringWidth(footer)) / 2, SIZE - PADDING);
        } finally {
            g.dispose();
        }
        return toPng(image);
    }

    static Color background(PhysicalFormat format) {
        return switch (format) {
            case VINYL -> new Color(0x2B, 0x2D, 0x42);
            case CD -> new Color(0x1F, 0x6F, 0x78);
            case CASSETTE -> new Color(0xB5, 0x5D, 0x2E);
        };
    }

    private void drawBackground(Graphics2D g, PhysicalFormat format) {
        Color base = background(format);
        g.setColor(base);
        g.fillRect(0, 0, SIZE, SIZE);
        // 형식을 알아보기 쉬운 가는 원 장식 (음반 홈처럼)
        g.setColor(base.brighter());
        g.setStroke(new BasicStroke(2f));
        for (int r = 120; r <= 270; r += 30) {
            g.drawOval(SIZE / 2 - r, SIZE / 2 - r, r * 2, r * 2);
        }
        g.setColor(base);
        g.fillRoundRect(PADDING - 20, SIZE / 2 - 150, SIZE - (PADDING - 20) * 2, 260, 24, 24);
    }

    static String footer(PhysicalFormat format, Integer releaseYear) {
        String name = format.label().toUpperCase(Locale.ROOT);
        return releaseYear == null ? name : name + " · " + releaseYear;
    }

    /** 폰트로 그릴 수 없는 글자를 빼고, 연속 공백을 하나로 줄인다 */
    static String displayable(Font font, String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (Character.isWhitespace(cp)) {
                sb.append(' ');
            } else if (!Character.isISOControl(cp) && font.canDisplay(cp)) {
                sb.appendCodePoint(cp);
            }
        });
        return sb.toString().replaceAll(" {2,}", " ").replaceAll("^\\s*-\\s*|\\s*-\\s*$", "").trim();
    }

    /** 단어 단위로 줄바꿈 (한 단어가 너무 길면 글자 단위로 자름). maxLines를 넘으면 마지막 줄 끝을 "…"로 */
    static List<String> wrap(String text, FontMetrics fm, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (fm.stringWidth(candidate) <= maxWidth) {
                current.setLength(0);
                current.append(candidate);
                continue;
            }
            if (!current.isEmpty()) {
                lines.add(current.toString());
                current.setLength(0);
            }
            // 한 줄에 안 들어가는 긴 단어는 글자 단위로 나눈다
            String rest = word;
            while (fm.stringWidth(rest) > maxWidth) {
                int cut = fitLength(rest, fm, maxWidth);
                lines.add(rest.substring(0, cut));
                rest = rest.substring(cut);
            }
            current.append(rest);
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        if (lines.size() <= maxLines) {
            return lines;
        }
        List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
        cut.set(maxLines - 1, ellipsize(cut.get(maxLines - 1), fm, maxWidth));
        return cut;
    }

    private static String ellipsize(String line, FontMetrics fm, int maxWidth) {
        String value = line;
        while (!value.isEmpty() && fm.stringWidth(value + "…") > maxWidth) {
            value = value.substring(0, value.offsetByCodePoints(value.length(), -1));
        }
        return value.stripTrailing() + "…";
    }

    /** maxWidth 안에 들어가는 앞부분 길이 (최소 한 글자, 서로게이트 쌍은 자르지 않음) */
    private static int fitLength(String text, FontMetrics fm, int maxWidth) {
        int end = text.offsetByCodePoints(0, 1);
        while (end < text.length()) {
            int next = text.offsetByCodePoints(end, 1);
            if (fm.stringWidth(text.substring(0, next)) > maxWidth) {
                break;
            }
            end = next;
        }
        return end;
    }

    private static byte[] toPng(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("커버 이미지를 만들지 못했습니다.", e);
        }
    }
}
