import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Draws the launcher icon: a wooden wheel with a crank over a dark key box. */
public class IconGen {
    public static void main(String[] a) throws Exception {
        String out = a[0];
        int[][] sizes = {{48, 0}, {72, 1}, {96, 2}, {144, 3}, {192, 4}};
        String[] dirs = {"mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi"};
        for (int[] s : sizes) {
            int n = s[0];
            BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(n / 192.0, n / 192.0);
            g.setPaint(new GradientPaint(0, 0, new Color(0x3A2210), 0, 192, new Color(0x140D08)));
            g.fill(new RoundRectangle2D.Double(8, 8, 176, 176, 44, 44));
            // keys
            for (int i = 0; i < 5; i++) {
                g.setColor(i == 2 ? new Color(0xFFB347) : new Color(0x2A2320));
                g.fill(new RoundRectangle2D.Double(24 + i * 22, 108, 18, 60, 6, 6));
            }
            // wheel
            g.setPaint(new RadialGradientPaint(new Point2D.Double(105, 62), 70f, new float[]{0f, 1f},
                    new Color[]{new Color(0xE0A060), new Color(0x6A3E1C)}));
            g.fill(new Ellipse2D.Double(78, 24, 90, 90));
            g.setColor(new Color(0x2A170A));
            g.setStroke(new BasicStroke(4));
            g.draw(new Ellipse2D.Double(78, 24, 90, 90));
            // crank
            g.setColor(new Color(0xBDB5AD));
            g.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(123, 69, 152, 40));
            g.setColor(new Color(0x1E1008));
            g.fill(new Ellipse2D.Double(142, 28, 22, 22));
            g.setColor(new Color(0x2A1A0E));
            g.fill(new Ellipse2D.Double(114, 60, 18, 18));
            // string
            g.setColor(new Color(0xF3E3C3));
            g.setStroke(new BasicStroke(2.5f));
            g.draw(new Line2D.Double(20, 96, 172, 96));
            g.dispose();
            File d = new File(out, dirs[s[1]]);
            d.mkdirs();
            ImageIO.write(img, "png", new File(d, "ic_launcher.png"));
        }
    }
}
