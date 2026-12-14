import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * dev 시연 데이터(DevCatalogInitializer)용 상품 예시 이미지 생성기.
 * 사진·로고 없이 코드로 그린 도형 아이콘과 상품명만 넣는다.
 * 저작권 문제 없음은 이 생성기가 만든 코드 생성 png에만 해당한다. sample-images의 사진(jpg)은 무료 사진 사이트 출처다.
 *
 * 실행 (backend 폴더에서, JDK 17):
 *   java tools/SampleImageGenerator.java <Bold 글꼴> <Regular 글꼴> src/main/resources/sample-images
 * 글꼴은 Noto Sans KR(SIL Open Font License)을 내려받아 쓴다. 글꼴 파일은 저장소에 넣지 않는다.
 *   https://github.com/notofonts/noto-cjk/tree/main/Sans/SubsetOTF/KR (NotoSansKR-Bold.otf, NotoSansKR-Regular.otf)
 *
 * 결과: 상품마다 {키}-1.png(대표·썸네일), {키}-2.png(확대), {키}-3.png(정보) 600×600.
 * 지금 sample-images는 일부 자리만 실제 사진(jpg)이고, 나머지 16자리는 이 생성기의 png다
 *   (사진이 없거나 브랜드 로고·캐릭터가 보여 뺀 자리. 목록은 SampleImageResourceTest.PNG_SLOTS).
 * 다시 실행하면 jpg가 있는 자리에도 png가 생기니, 같은 자리에 jpg가 있는 png는 지운다 (SampleImageResourceTest가 확인).
 * 상품 이름·키를 바꾸면 DevCatalogInitializer의 상품 목록도 같이 바꾼다.
 */
public class SampleImageGenerator {

    static final int SIZE = 600;

    /** 카테고리 색 계열: 상품별 밝은 배경 여러 개, 확대 컷 배경(중간), 선·글자(진한) */
    record Palette(String category, Color[] lights, Color mid, Color dark) {
    }

    static final Palette FIGURE = new Palette("피규어·굿즈",
            colors(0xE6DDF8, 0xDCD0F4, 0xEEE8FB), new Color(0x8C77CF), new Color(0x46337F));
    static final Palette FASHION = new Palette("패션",
            colors(0xD8E4F6, 0xE3EBF8), new Color(0x5C80BD), new Color(0x1F3A68));
    static final Palette BEAUTY = new Palette("뷰티",
            colors(0xFADDE3, 0xFCE7EA), new Color(0xD97A92), new Color(0x8A2F4C));
    static final Palette LIVING = new Palette("리빙·가전",
            colors(0xD6EFE5, 0xCDEAE1, 0xDFF3EC, 0xD3ECEA), new Color(0x4FA58A), new Color(0x1C5A48));

    enum Icon { FIGURE, GAME, STAND, SHOES, JACKET, SUNSCREEN, CREAM, POT, COFFEE, SPEAKER, TUMBLER }

    /** key: 파일 이름, shade: 카테고리 안에서 몇 번째 밝은 배경을 쓸지 */
    record Item(String key, String name, Palette palette, int shade, Icon icon, String condition) {
    }

    static final List<Item> ITEMS = List.of(
            new Item("figure", "애니 캐릭터 한정 피규어", FIGURE, 0, Icon.FIGURE, "새 상품"),
            new Item("game", "레트로 휴대용 게임기", FIGURE, 1, Icon.GAME, "중고"),
            new Item("stand", "단종 한정 아크릴 스탠드", FIGURE, 2, Icon.STAND, "새 상품 · 단종"),
            new Item("shoes", "한정판 러닝화", FASHION, 0, Icon.SHOES, "새 상품"),
            new Item("denim", "빈티지 데님 재킷", FASHION, 1, Icon.JACKET, "중고"),
            new Item("sunscreen", "비건 선크림 세트", BEAUTY, 0, Icon.SUNSCREEN, "새 상품"),
            new Item("cream", "시카 진정 크림", BEAUTY, 1, Icon.CREAM, "새 상품"),
            new Item("pot", "무쇠 주물 냄비", LIVING, 0, Icon.POT, "새 상품"),
            new Item("coffee", "핸드드립 커피 세트", LIVING, 1, Icon.COFFEE, "새 상품"),
            new Item("speaker", "구형 블루투스 스피커", LIVING, 2, Icon.SPEAKER, "중고 · 단종"),
            new Item("tumbler", "스테인리스 텀블러", LIVING, 3, Icon.TUMBLER, "새 상품"));

    static Font bold;
    static Font regular;

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.err.println("사용법: java tools/SampleImageGenerator.java <Bold 글꼴> <Regular 글꼴> <출력 폴더>");
            System.exit(1);
        }
        bold = Font.createFont(Font.TRUETYPE_FONT, new File(args[0]));
        regular = Font.createFont(Font.TRUETYPE_FONT, new File(args[1]));
        Path out = Path.of(args[2]);
        Files.createDirectories(out);
        for (Item item : ITEMS) {
            write(thumbnail(item), out.resolve(item.key() + "-1.png"));
            write(closeUp(item), out.resolve(item.key() + "-2.png"));
            write(info(item), out.resolve(item.key() + "-3.png"));
        }
        System.out.println(ITEMS.size() * 3 + "장 생성: " + out.toAbsolutePath());
    }

    /** 1장: 대표(썸네일). 밝은 배경 + 아이콘 + 상품명 */
    static BufferedImage thumbnail(Item item) {
        Palette p = item.palette();
        BufferedImage image = canvas(p.lights()[item.shade()]);
        Graphics2D g = graphics(image);
        drawText(g, p.category(), regular.deriveFont(24f), p.dark(), 40, 60, false);
        drawIcon(g, item.icon(), 300, 265, 1.0, Color.WHITE, p.mid(), p.dark());
        drawCentered(g, item.name(), bold, 40f, p.dark(), 505);
        g.dispose();
        return image;
    }

    /** 2장: 확대 컷. 중간 색 배경 + 큰 아이콘 */
    static BufferedImage closeUp(Item item) {
        Palette p = item.palette();
        BufferedImage image = canvas(p.mid());
        Graphics2D g = graphics(image);
        drawIcon(g, item.icon(), 300, 285, 1.55, Color.WHITE, p.lights()[item.shade()], p.dark());
        drawCentered(g, item.name(), bold, 28f, Color.WHITE, 560);
        g.dispose();
        return image;
    }

    /** 3장: 정보 컷. 작은 아이콘 + 상품명·카테고리·상태 */
    static BufferedImage info(Item item) {
        Palette p = item.palette();
        BufferedImage image = canvas(p.lights()[item.shade()]);
        Graphics2D g = graphics(image);
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Double(50, 50, 500, 500, 48, 48));
        drawIcon(g, item.icon(), 300, 185, 0.6, Color.WHITE, p.lights()[item.shade()], p.dark());
        drawCentered(g, item.name(), bold, 34f, p.dark(), 340);
        drawCentered(g, "카테고리  " + p.category(), regular, 26f, p.dark(), 400);
        drawCentered(g, "상태  " + item.condition(), regular, 26f, p.dark(), 445);
        drawCentered(g, "시연용 예시 이미지", regular, 20f, p.mid(), 515);
        g.dispose();
        return image;
    }

    // ---------- 아이콘 (가운데 기준 약 260×260, scale로 크기 조절) ----------

    static void drawIcon(Graphics2D g, Icon icon, double cx, double cy, double scale,
                         Color fill, Color accent, Color line) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        g.scale(scale, scale);
        g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Painter d = new Painter(g, fill, accent, line);
        switch (icon) {
            case FIGURE -> {
                d.shape(new Ellipse2D.Double(-90, 95, 180, 36), d.accent);
                d.shape(new RoundRectangle2D.Double(-55, -5, 110, 105, 40, 40), d.fill);
                d.shape(star(0, -60, 62, 28), d.fill);
                d.shape(new Ellipse2D.Double(-22, -70, 12, 14), d.line);
                d.shape(new Ellipse2D.Double(10, -70, 12, 14), d.line);
                d.shape(new RoundRectangle2D.Double(-30, 30, 60, 22, 10, 10), d.accent);
            }
            case GAME -> {
                d.shape(new RoundRectangle2D.Double(-85, -125, 170, 250, 36, 36), d.fill);
                d.shape(new RoundRectangle2D.Double(-60, -100, 120, 95, 12, 12), d.accent);
                d.shape(new RoundRectangle2D.Double(-58, 35, 54, 18, 6, 6), d.line);
                d.shape(new RoundRectangle2D.Double(-40, 17, 18, 54, 6, 6), d.line);
                d.shape(new Ellipse2D.Double(22, 40, 22, 22), d.accent);
                d.shape(new Ellipse2D.Double(46, 20, 22, 22), d.accent);
            }
            case STAND -> {
                d.shape(new RoundRectangle2D.Double(-110, 85, 220, 40, 16, 16), d.accent);
                d.shape(new RoundRectangle2D.Double(-75, -125, 150, 200, 50, 50), d.fill);
                d.shape(new Ellipse2D.Double(-30, -90, 60, 60), d.accent);
                d.shape(new RoundRectangle2D.Double(-42, -25, 84, 75, 30, 30), d.accent);
            }
            case SHOES -> {
                Path2D upper = new Path2D.Double();
                upper.moveTo(-125, 55);
                upper.lineTo(-115, -25);
                upper.curveTo(-90, -30, -60, -45, -45, -70);
                upper.lineTo(5, -35);
                upper.curveTo(40, -10, 95, 0, 120, 25);
                upper.lineTo(125, 55);
                upper.closePath();
                d.shape(upper, d.fill);
                d.shape(new RoundRectangle2D.Double(-135, 50, 270, 34, 30, 30), d.accent);
                d.line(-40, -40, -20, -25);
                d.line(-25, -52, -5, -36);
                d.line(-55, -25, -35, -10);
            }
            case JACKET -> {
                Path2D body = new Path2D.Double();
                body.moveTo(-40, -120);
                body.lineTo(-120, -80);
                body.lineTo(-135, 60);
                body.lineTo(-95, 65);
                body.lineTo(-85, -20);
                body.lineTo(-85, 120);
                body.lineTo(85, 120);
                body.lineTo(85, -20);
                body.lineTo(95, 65);
                body.lineTo(135, 60);
                body.lineTo(120, -80);
                body.lineTo(40, -120);
                body.lineTo(0, -75);
                body.closePath();
                d.shape(body, d.fill);
                d.line(0, -75, 0, 120);
                d.shape(new RoundRectangle2D.Double(-65, -30, 45, 34, 8, 8), d.accent);
                d.shape(new RoundRectangle2D.Double(20, -30, 45, 34, 8, 8), d.accent);
            }
            case SUNSCREEN -> {
                d.shape(new Ellipse2D.Double(25, -125, 90, 90), d.accent);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * 2 * i / 8;
                    d.line(70 + Math.cos(a) * 62, -80 + Math.sin(a) * 62, 70 + Math.cos(a) * 80, -80 + Math.sin(a) * 80);
                }
                Path2D tube = new Path2D.Double();
                tube.moveTo(-95, -70);
                tube.lineTo(5, -70);
                tube.lineTo(-10, 80);
                tube.lineTo(-80, 80);
                tube.closePath();
                d.shape(tube, d.fill);
                d.shape(new RoundRectangle2D.Double(-75, 80, 60, 45, 10, 10), d.accent);
                d.shape(new RoundRectangle2D.Double(-75, -25, 60, 40, 10, 10), d.accent);
            }
            case CREAM -> {
                d.shape(new RoundRectangle2D.Double(-115, -20, 230, 140, 40, 40), d.fill);
                d.shape(new RoundRectangle2D.Double(-105, -85, 210, 70, 24, 24), d.accent);
                Path2D leaf = new Path2D.Double();
                leaf.moveTo(-35, 70);
                leaf.curveTo(-35, 20, 10, 10, 40, 15);
                leaf.curveTo(40, 55, 0, 75, -35, 70);
                leaf.closePath();
                d.shape(leaf, d.accent);
                d.line(-30, 65, 20, 30);
            }
            case POT -> {
                d.shape(new RoundRectangle2D.Double(-150, -15, 50, 26, 14, 14), d.accent);
                d.shape(new RoundRectangle2D.Double(100, -15, 50, 26, 14, 14), d.accent);
                d.shape(new RoundRectangle2D.Double(-110, -30, 220, 145, 50, 50), d.fill);
                d.shape(new Ellipse2D.Double(-120, -65, 240, 60), d.accent);
                d.shape(new RoundRectangle2D.Double(-22, -95, 44, 30, 14, 14), d.fill);
            }
            case COFFEE -> {
                Path2D dripper = new Path2D.Double();
                dripper.moveTo(-90, -120);
                dripper.lineTo(90, -120);
                dripper.lineTo(30, -30);
                dripper.lineTo(-30, -30);
                dripper.closePath();
                d.shape(dripper, d.accent);
                d.shape(new RoundRectangle2D.Double(-75, -35, 150, 18, 8, 8), d.fill);
                d.shape(new Ellipse2D.Double(60, 5, 70, 70), d.fill);
                d.shape(new Ellipse2D.Double(80, 25, 30, 30), null);
                d.shape(new RoundRectangle2D.Double(-85, -10, 170, 125, 40, 40), d.fill);
                d.line(-40, 30, -40, 60);
                d.line(0, 20, 0, 70);
                d.line(40, 30, 40, 60);
            }
            case SPEAKER -> {
                d.shape(new RoundRectangle2D.Double(-95, -125, 190, 250, 40, 40), d.fill);
                d.shape(new Ellipse2D.Double(-65, -10, 130, 130), d.accent);
                d.shape(new Ellipse2D.Double(-25, 30, 50, 50), d.fill);
                d.shape(new Ellipse2D.Double(-28, -95, 56, 56), d.accent);
            }
            case TUMBLER -> {
                Path2D body = new Path2D.Double();
                body.moveTo(-75, -80);
                body.lineTo(75, -80);
                body.lineTo(55, 125);
                body.lineTo(-55, 125);
                body.closePath();
                d.shape(body, d.fill);
                d.shape(new RoundRectangle2D.Double(-85, -120, 170, 45, 18, 18), d.accent);
                d.shape(new RoundRectangle2D.Double(-30, -132, 60, 16, 8, 8), d.fill);
                Path2D band = new Path2D.Double();
                band.moveTo(-69, -10);
                band.lineTo(69, -10);
                band.lineTo(65, 30);
                band.lineTo(-65, 30);
                band.closePath();
                d.shape(band, d.accent);
            }
        }
        g.setTransform(saved);
    }

    /** 채우고(fill이 null이면 배경을 비우지 않음) 같은 선 색으로 테두리를 그린다 */
    record Painter(Graphics2D g, Color fill, Color accent, Color line) {
        void shape(Shape s, Color color) {
            if (color != null) {
                g.setColor(color);
                g.fill(s);
            }
            if (color != line) {
                g.setColor(line);
                g.draw(s);
            }
        }

        void line(double x1, double y1, double x2, double y2) {
            g.setColor(line);
            g.draw(new Line2D.Double(x1, y1, x2, y2));
        }
    }

    static Shape star(double cx, double cy, double outer, double inner) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? outer : inner;
            double a = -Math.PI / 2 + Math.PI * i / 5;
            double x = cx + Math.cos(a) * r;
            double y = cy + Math.sin(a) * r;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.closePath();
        return path;
    }

    // ---------- 공통 ----------

    static Color[] colors(int... rgb) {
        Color[] result = new Color[rgb.length];
        for (int i = 0; i < rgb.length; i++) {
            result[i] = new Color(rgb[i]);
        }
        return result;
    }

    static BufferedImage canvas(Color background) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(background);
        g.fillRect(0, 0, SIZE, SIZE);
        g.dispose();
        return image;
    }

    static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    /** 가운데 정렬. 폭이 520px을 넘으면 글자 크기를 줄인다 */
    static void drawCentered(Graphics2D g, String text, Font base, float size, Color color, int baseline) {
        Font font = base.deriveFont(size);
        while (g.getFontMetrics(font).stringWidth(text) > 520 && size > 16) {
            size -= 2;
            font = base.deriveFont(size);
        }
        drawText(g, text, font, color, 0, baseline, true);
    }

    static void drawText(Graphics2D g, String text, Font font, Color color, int x, int baseline, boolean center) {
        g.setFont(font);
        g.setColor(color);
        FontMetrics metrics = g.getFontMetrics();
        int left = center ? (SIZE - metrics.stringWidth(text)) / 2 : x;
        g.drawString(text, left, baseline);
    }

    static void write(BufferedImage image, Path file) throws Exception {
        if (!ImageIO.write(image, "png", file.toFile())) {
            throw new IllegalStateException("PNG 저장 실패: " + file);
        }
    }
}
