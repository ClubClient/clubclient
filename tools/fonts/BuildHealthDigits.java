import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Builds Club's ten tabular health numerals. Run from the project root
 * with java tools/fonts/BuildHealthDigits.java. No system font or external tools.
 * The design grid is 100 units/em. Round joins let us use a single signed
 * distance in all three channels of the existing MSDF sampler.
 */
public class BuildHealthDigits {
    private static final String[] PATHS = {
        "M 34 8 C 19 8 13 19 13 39 C 13 59 19 70 34 70 C 49 70 55 59 55 39 C 55 19 49 8 34 8 Z",
        "M 17 21 L 36 9 L 36 69 M 18 69 L 53 69",
        "M 14 23 C 18 3 55 2 54 24 C 54 39 34 44 14 66 L 14 69 L 55 69",
        "M 15 18 C 24 3 53 5 53 23 C 53 32 45 38 32 38 C 45 38 55 42 55 54 C 55 73 24 76 13 59",
        "M 46 69 L 46 9 L 39 9 L 10 50 L 58 50",
        "M 53 9 L 18 9 L 15 36 C 29 28 55 29 55 51 C 55 73 26 76 13 61",
        "M 51 15 C 37 0 13 8 13 42 C 13 60 21 70 35 70 C 62 70 62 33 36 33 C 24 33 14 40 14 51",
        "M 13 9 L 55 9 L 55 12 C 41 29 31 48 26 69",
        "M 34 37 C 9 37 9 8 34 8 C 59 8 59 37 34 37 C 5 37 5 70 34 70 C 63 70 63 37 34 37 Z",
        "M 17 63 C 31 78 55 70 55 36 C 55 18 47 8 33 8 C 6 8 6 45 32 45 C 44 45 54 38 54 27"
    };
    private static final int WIDTH = 88, HEIGHT = 100, RANGE = 12;
    private static final double STROKE = 15.5;
    private static List<Line2D.Double> segments(String commands) {
        Path2D.Double path = new Path2D.Double();
        try (var scanner = new java.util.Scanner(commands).useLocale(Locale.ROOT)) {
            while (scanner.hasNext()) switch (scanner.next()) {
                case "M" -> path.moveTo(scanner.nextDouble(), scanner.nextDouble());
                case "L" -> path.lineTo(scanner.nextDouble(), scanner.nextDouble());
                case "C" -> path.curveTo(scanner.nextDouble(), scanner.nextDouble(),
                        scanner.nextDouble(), scanner.nextDouble(), scanner.nextDouble(), scanner.nextDouble());
                case "Z" -> path.closePath();
                default -> throw new IllegalArgumentException(commands);
            }
        }
        var result = new ArrayList<Line2D.Double>();
        double x = 0, y = 0;
        double[] pt = new double[6];
        for (var it = path.getPathIterator(null, .045); !it.isDone(); it.next()) {
            int type = it.currentSegment(pt);
            if (type == PathIterator.SEG_LINETO) result.add(new Line2D.Double(x, y, pt[0], pt[1]));
            x = pt[0]; y = pt[1];
        }
        return result;
    }

    public static void main(String[] args) throws Exception {
        Path folder = Path.of("src/main/resources/assets/club/ui/font/msdf");
        var image = new BufferedImage(WIDTH * 5, HEIGHT * 2, BufferedImage.TYPE_INT_RGB);
        var glyphs = new ArrayList<String>();
        for (int digit = 0; digit < PATHS.length; digit++) {
            var segments = segments(PATHS[digit]);
            int x = digit % 5 * WIDTH, y = digit / 5 * HEIGHT;
            for (int j = 0; j < HEIGHT; j++) for (int i = 0; i < WIDTH; i++) {
                double d2 = Double.POSITIVE_INFINITY;
                for (var segment : segments) d2 = Math.min(d2, segment.ptSegDistSq(i + .5 - 10, j + .5 - 11));
                double distance = STROKE / 2 - Math.sqrt(d2);
                // Allow a little over one pixel of edge coverage at small HUD sizes.
                int encoded = Math.clamp(Math.round(255 * (.5 + distance / (RANGE * 1.16))), 0, 255);
                image.setRGB(x + i, y + j, encoded * 0x010101);
            }
            int top = image.getHeight() - y;
            glyphs.add("""
                    {"unicode":%d,"advance":0.68,"planeBounds":{"left":-0.1,"bottom":-0.11,"right":0.78,"top":0.89},
                     "atlasBounds":{"left":%d,"bottom":%d,"right":%d,"top":%d},"path":"%s"}"""
                     .formatted(48 + digit, x, top - HEIGHT, x + WIDTH, top, PATHS[digit]));
        }
        String json = """
                {"atlas":{"width":%d,"height":%d,"distanceRange":%d},
                 "metrics":{"lineHeight":1,"ascender":0.89,"descender":-0.11},
                 "stroke":%s,"glyphs":[%s]}
                """.formatted(image.getWidth(), image.getHeight(), RANGE, STROKE, String.join(",\n", glyphs));
        ImageIO.write(image, "png", folder.resolve("health.png").toFile());
        Files.writeString(folder.resolve("health.json"), json);
    }
}
