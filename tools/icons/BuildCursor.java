import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Run 'java tools/icons/BuildCursor.java' from the repository root to regenerate the pointer atlas. */
final class BuildCursor {
    private static final int CELL = 64, SAMPLES = 6;
    private static final Color RIM = new Color(0x291822);

    public static void main(String[] args) throws Exception {
        BufferedImage sheet = new BufferedImage(16 * CELL, 3 * CELL, BufferedImage.TYPE_INT_ARGB);
        Graphics2D out = sheet.createGraphics();
        for (int i = 0; i < 16; ++i) {
            for (int state = 0; state < 3; ++state) {
                var cell = new BufferedImage(CELL * SAMPLES, CELL * SAMPLES, BufferedImage.TYPE_INT_ARGB_PRE);
                var g = cell.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.scale(SAMPLES, SAMPLES);
                double scale = (16 + 2 * i) / 22.;
                if (state == 2) {
                    g.translate(32, 32);
                    g.scale(scale, scale);
                    caret(g);
                } else {
                    g.translate(8, 8);
                    if (state == 1) scale *= .93;
                    g.scale(scale, scale);
                    arrow(g, state == 1);
                }
                g.dispose();
                out.drawImage(cell.getScaledInstance(CELL, CELL, Image.SCALE_AREA_AVERAGING),
                        i * CELL, state * CELL, null);
            }
        }
        out.dispose();
        ImageIO.write(sheet, "png", new File("src/main/resources/assets/club/ui/cursors.png"));
    }

    private static void edge(Graphics2D g, Shape shape, float width, Color ink) {
        g.setColor(ink);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }

    private static void arrow(Graphics2D g, boolean down) {
        var path = new Path2D.Float();
        path.moveTo(.3, 1.1);
        path.quadTo(.2, -.3, 1.35, .63);
        path.lineTo(15.15, 11.6);
        path.quadTo(16.45, 12.75, 14.67, 12.93);
        path.lineTo(10.47, 13.28);
        path.quadTo(9.68, 13.35, 10.08, 14.1);
        path.lineTo(12.62, 18.93);
        path.quadTo(13.13, 20.05, 12.1, 20.6);
        path.lineTo(10.52, 21.39);
        path.quadTo(9.45, 21.9, 8.91, 20.82);
        path.lineTo(6.45, 15.92);
        path.quadTo(6.09, 15.23, 5.57, 15.78);
        path.lineTo(2.61, 18.84);
        path.quadTo(1.43, 20.06, 1.31, 18.4);
        path.closePath();
        g.translate(0, .85);
        edge(g, path, 4, new Color(29, 11, 23, 36));
        g.translate(0, -.85);
        edge(g, path, 2.45f, RIM);
        Color top = down ? new Color(0xFFEBF3) : new Color(0xFFFCFE);
        Color end = down ? new Color(0xEB80A8) : new Color(0xEC9AB9);
        g.setPaint(new LinearGradientPaint(3, 2, 9, 21, new float[]{0, .6f, 1},
                new Color[]{top, down ? new Color(0xFFB7D1) : new Color(0xFFDAE8), end}));
        g.fill(path);
    }

    private static void caret(Graphics2D g) {
        var path = new Path2D.Float();
        path.moveTo(-3.3, -8.7);
        path.curveTo(-1, -8.7, 0, -8, 0, -6.3);
        path.lineTo(0, 6.3);
        path.quadTo(0, 8.7, -3.3, 8.7);
        path.moveTo(3.3, -8.7);
        path.quadTo(0, -8.7, 0, -6.3);
        path.moveTo(3.3, 8.7);
        path.quadTo(0, 8.7, 0, 6.3);
        edge(g, path, 3.8f, RIM);
        edge(g, path, 1.8f, new Color(0xFFD8E8));
    }
}
