import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Рисует иконку OpelDiag без внешних картинок: тёмный циферблат, дуга
 * «прибора» с бирюзовым свечением, оранжевая зона и линия диагностики.
 *
 * Запуск:
 *   java tools/icon/IconRender.java <resDir> <masterPng>
 */
public final class IconRender {

    private static final int BASE = 1024;
    private static final float CX = 512f;
    private static final float CY = 512f;

    private IconRender() {
    }

    public static void main(String[] args) throws Exception {
        File res = new File(args.length > 0 ? args[0] : "app/src/main/res");
        File master = new File(args.length > 1 ? args[1] : "artifacts/icon/icon-master.png");
        master.getParentFile().mkdirs();

        BufferedImage full = render(1024, Mode.ROUNDED_SQUARE);
        ImageIO.write(full, "png", master);

        int[] legacy = {48, 72, 96, 144, 192};
        String[] densities = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        for (int i = 0; i < legacy.length; i++) {
            File dir = new File(res, "mipmap-" + densities[i]);
            dir.mkdirs();
            ImageIO.write(render(legacy[i], Mode.ROUNDED_SQUARE),
                    "png", new File(dir, "ic_launcher.png"));
            ImageIO.write(render(legacy[i], Mode.ROUND),
                    "png", new File(dir, "ic_launcher_round.png"));
            ImageIO.write(render((int) Math.round(108.0 * legacy[i] / 48.0), Mode.FOREGROUND),
                    "png", new File(dir, "ic_launcher_foreground.png"));
        }
    }

    private enum Mode {ROUNDED_SQUARE, ROUND, FOREGROUND}

    private static BufferedImage render(int size, Mode mode) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(size / (double) BASE, size / (double) BASE);

        if (mode != Mode.FOREGROUND) {
            Shape clip = mode == Mode.ROUND
                    ? new Ellipse2D.Float(0, 0, BASE, BASE)
                    : new RoundRectangle2D.Float(0, 0, BASE, BASE, 238, 238);
            g.setClip(clip);
            drawBackground(g);
            drawEmblem(g, mode == Mode.ROUND ? 0.86 : 0.94);
            drawEdge(g, clip);
        } else {
            drawEmblem(g, 0.80);
        }
        g.dispose();
        return image;
    }

    private static void drawBackground(Graphics2D g) {
        LinearGradientPaint background = new LinearGradientPaint(
                0, 0, 0, BASE,
                new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(0x1B3145), new Color(0x101D2A), new Color(0x070C12)});
        g.setPaint(background);
        g.fillRect(0, 0, BASE, BASE);

        RadialGradientPaint glow = new RadialGradientPaint(
                new Point2D.Float(512, 470), 520f,
                new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(0, 224, 245, 36), new Color(0, 160, 210, 12), new Color(0, 0, 0, 0)});
        g.setPaint(glow);
        g.fillRect(0, 0, BASE, BASE);
    }

    private static void drawEmblem(Graphics2D g, double scale) {
        Graphics2D e = (Graphics2D) g.create();
        e.translate(CX, CY);
        e.scale(scale, scale);
        e.translate(-CX, -CY);

        // Мягкое свечение вокруг прибора.
        RadialGradientPaint halo = new RadialGradientPaint(
                new Point2D.Float(CX, CY), 470f,
                new float[]{0f, 0.55f, 0.86f, 1f},
                new Color[]{new Color(0, 224, 245, 38), new Color(0, 200, 235, 16),
                        new Color(0, 180, 220, 5), new Color(0, 0, 0, 0)});
        e.setPaint(halo);
        e.fill(new Ellipse2D.Float(CX - 470, CY - 470, 940, 940));

        // Корпус циферблата.
        float dial = 330f;
        RadialGradientPaint disc = new RadialGradientPaint(
                new Point2D.Float(CX - 55, CY - 70), 430f,
                new float[]{0f, 0.58f, 1f},
                new Color[]{new Color(0x163144), new Color(0x0D1B28), new Color(0x070D14)});
        e.setPaint(disc);
        e.fill(new Ellipse2D.Float(CX - dial, CY - dial, dial * 2, dial * 2));

        // Тонкие концентрические обводки корпуса.
        e.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        e.setColor(new Color(0x2B4A60));
        e.draw(new Ellipse2D.Float(CX - dial + 5, CY - dial + 5, dial * 2 - 10, dial * 2 - 10));
        e.setStroke(new BasicStroke(3f));
        e.setColor(new Color(255, 255, 255, 24));
        e.draw(new Ellipse2D.Float(CX - dial + 22, CY - dial + 22, dial * 2 - 44, dial * 2 - 44));

        // Деления по дуге.
        for (int deg = 150; deg <= 390; deg += 30) {
            double rad = Math.toRadians(deg);
            float inner = 262f;
            float outer = deg % 60 == 30 ? 286f : 276f;
            float x1 = CX + (float) (Math.cos(rad) * inner);
            float y1 = CY + (float) (Math.sin(rad) * inner);
            float x2 = CX + (float) (Math.cos(rad) * outer);
            float y2 = CY + (float) (Math.sin(rad) * outer);
            e.setColor(new Color(105, 145, 170, 150));
            e.setStroke(new BasicStroke(deg % 60 == 30 ? 9f : 6f,
                    BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            e.draw(new java.awt.geom.Line2D.Float(x1, y1, x2, y2));
        }

        // Дуга прибора: 135° (низ-лево) → 405° (низ-право), разрыв снизу.
        float arcRadius = 306f;
        Path2D cyanArc = arc(CX, CY, arcRadius, 135, 378);
        Path2D amberArc = arc(CX, CY, arcRadius, 378, 405);
        drawGlowingPath(e, cyanArc, new Color(0, 224, 245), 58f);
        drawGlowingPath(e, amberArc, new Color(255, 184, 77), 58f);

        LinearGradientPaint arcPaint = new LinearGradientPaint(
                new Point2D.Float(210, 820), new Point2D.Float(800, 230),
                new float[]{0f, 0.5f, 1f},
                new Color[]{new Color(0x00A8D8), new Color(0x00E0F5), new Color(0x5CF2FF)});
        e.setPaint(arcPaint);
        e.setStroke(new BasicStroke(34f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        e.draw(cyanArc);

        e.setPaint(new LinearGradientPaint(
                new Point2D.Float(650, 760), new Point2D.Float(800, 640),
                new float[]{0f, 1f},
                new Color[]{new Color(0xFFB84D), new Color(0xFFD37A)}));
        e.setStroke(new BasicStroke(34f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        e.draw(amberArc);

        // Линия диагностики внутри циферблата.
        Path2D pulse = new Path2D.Float();
        pulse.moveTo(312, 536);
        pulse.lineTo(395, 536);
        pulse.lineTo(447, 536);
        pulse.lineTo(478, 462);
        pulse.lineTo(510, 620);
        pulse.lineTo(551, 402);
        pulse.lineTo(594, 598);
        pulse.lineTo(622, 516);
        pulse.lineTo(654, 516);
        pulse.lineTo(700, 516);

        drawGlowingPath(e, pulse, new Color(0, 224, 245), 44f);

        e.setPaint(new LinearGradientPaint(
                new Point2D.Float(312, 536), new Point2D.Float(700, 516),
                new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(0xD8FBFF), new Color(0x78EEFF), new Color(0x00E0F5)}));
        e.setStroke(new BasicStroke(30f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        e.draw(pulse);

        // Оранжевая точка на конце линии — как маркер живых данных.
        e.setPaint(new RadialGradientPaint(
                new Point2D.Float(700, 516), 66f,
                new float[]{0f, 0.35f, 1f},
                new Color[]{new Color(255, 184, 77, 120), new Color(255, 184, 77, 30),
                        new Color(255, 184, 77, 0)}));
        e.fill(new Ellipse2D.Float(634, 450, 132, 132));
        e.setColor(new Color(0xFFB84D));
        e.fill(new Ellipse2D.Float(676, 492, 48, 48));
        e.setColor(new Color(255, 255, 255, 200));
        e.fill(new Ellipse2D.Float(687, 503, 16, 16));

        e.dispose();
    }

    private static void drawGlowingPath(Graphics2D g, Shape shape, Color color, float width) {
        g.setStroke(new BasicStroke(width * 1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 16));
        g.draw(shape);
        g.setStroke(new BasicStroke(width * 1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 30));
        g.draw(shape);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 55));
        g.draw(shape);
    }

    private static Path2D arc(float cx, float cy, float r, double fromDeg, double toDeg) {
        Path2D path = new Path2D.Float();
        int steps = 96;
        for (int i = 0; i <= steps; i++) {
            double deg = fromDeg + (toDeg - fromDeg) * i / steps;
            double rad = Math.toRadians(deg);
            float x = cx + (float) (Math.cos(rad) * r);
            float y = cy + (float) (Math.sin(rad) * r);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        return path;
    }

    private static void drawEdge(Graphics2D g, Shape clip) {
        g.setClip(null);
        g.setStroke(new BasicStroke(8f));
        g.setColor(new Color(255, 255, 255, 20));
        g.draw(clip);
    }
}
