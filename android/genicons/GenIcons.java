import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/** Generates launcher icons (round + square) for the Queue Dialer app. */
public class GenIcons {
    static final int[] SIZES = {48, 72, 96, 144, 192, 512};

    public static void main(String[] args) throws IOException {
        String outDir = args.length > 0 ? args[0] : "icons";
        new File(outDir).mkdirs();
        for (int sz : SIZES) {
            write(new File(outDir, "icon_" + sz + ".png"), sz, false);
            write(new File(outDir, "icon_round_" + sz + ".png"), sz, true);
        }
        System.out.println("Wrote icons to " + outDir);
    }

    static void write(File f, int sz, boolean round) throws IOException {
        BufferedImage img = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Background gradient
        RadialGradientPaint bg = new RadialGradientPaint(
                new Point2D.Float(sz * 0.32f, sz * 0.30f), sz * 0.75f,
                new float[]{0.0f, 1.0f},
                new Color[]{new Color(0x45B37B), new Color(0x1F7A4D)});
        if (round) {
            g.setPaint(bg);
            g.fill(new Ellipse2D.Double(0, 0, sz, sz));
        } else {
            g.setPaint(bg);
            g.fillRect(0, 0, sz, sz);
        }

        // Phone glyph
        g.setColor(new Color(0xFFFFFF));
        int stroke = Math.max(2, sz / 48);
        g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        int pad = sz / 5;
        int x0 = pad, y0 = sz * 3 / 10;
        int w = sz - 2 * pad;
        // handset arc
        g.drawArc(x0, y0, w, w, 120, 240);
        g.drawArc(x0, y0, w, w, 300, 240);
        // base line
        int baseY = y0 + w + sz / 12;
        g.fillRect(x0 + w / 3, baseY - stroke / 2, w / 3, stroke);
        // spark
        g.fillOval(sz * 3 / 5, sz / 12, sz / 5, sz / 5);

        g.dispose();
        ImageIO.write(img, "png", f);
    }
}