package com.photodeck;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import javax.imageio.ImageIO;

/**
 * Draws the PhotoDeck logo with Java2D, so the same artwork is used for the
 * window icon, the About dialog and the generated Windows .ico file.
 * Run "java com.photodeck.Logo resources" to (re)generate logo.png and icon.ico.
 */
public final class Logo {
    private Logo() { }

    public static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double u = size / 100.0;

        g.setPaint(new GradientPaint(0, 0, new Color(0x6C5CE7), size, size, new Color(0x00B8D4)));
        g.fill(new RoundRectangle2D.Double(4 * u, 4 * u, 92 * u, 92 * u, 24 * u, 24 * u));

        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke((float) Math.max(1.0, 5 * u)));
        g.draw(new RoundRectangle2D.Double(20 * u, 26 * u, 60 * u, 48 * u, 8 * u, 8 * u));
        g.fill(new Ellipse2D.Double(60 * u, 34 * u, 10 * u, 10 * u));

        Path2D hills = new Path2D.Double();
        hills.moveTo(24 * u, 70 * u);
        hills.lineTo(42 * u, 48 * u);
        hills.lineTo(54 * u, 62 * u);
        hills.lineTo(62 * u, 54 * u);
        hills.lineTo(76 * u, 70 * u);
        hills.closePath();
        g.fill(hills);
        g.dispose();
        return img;
    }

    /** Generates resources/logo.png and resources/icon.ico (PNG-compressed ICO). */
    public static void main(String[] args) throws IOException {
        File dir = new File(args.length > 0 ? args[0] : "resources");
        Files.createDirectories(dir.toPath());
        ImageIO.write(render(256), "png", new File(dir, "logo.png"));

        int[] sizes = {16, 32, 48, 64, 128, 256};
        byte[][] pngs = new byte[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(render(sizes[i]), "png", bos);
            pngs[i] = bos.toByteArray();
        }
        int offset = 6 + 16 * sizes.length;
        int total = offset;
        for (byte[] p : pngs) total += p.length;
        ByteBuffer buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        buf.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i] >= 256 ? 0 : sizes[i];
            buf.put((byte) s).put((byte) s).put((byte) 0).put((byte) 0);
            buf.putShort((short) 1).putShort((short) 32);
            buf.putInt(pngs[i].length).putInt(offset);
            offset += pngs[i].length;
        }
        for (byte[] p : pngs) buf.put(p);
        Files.write(new File(dir, "icon.ico").toPath(), buf.array());
        System.out.println("Generated " + new File(dir, "icon.ico").getAbsolutePath());
    }
}
