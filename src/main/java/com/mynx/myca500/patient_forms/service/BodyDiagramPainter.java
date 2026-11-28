package com.mynx.myca500.patient_forms.service;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;


final class BodyDiagramPainter {

    static final int MAX_SIDE = 1600;
    private static final Color MARKER = new Color(0xDC, 0x26, 0x26);
    private static final Color BOX = new Color(0x33, 0x33, 0x33);

    private static final int[] DIGITS = {
            0b0111111, 0b0000110, 0b1011011, 0b1001111, 0b1100110,
            0b1101101, 0b1111101, 0b0000111, 0b1111111, 0b1101111};

    record Marker(int number, double x, double y) {
    }

    private BodyDiagramPainter() {
    }

    static boolean onImage(Double x, Double y) {
        return x != null && y != null && x >= 0 && x <= 1 && y >= 0 && y <= 1;
    }

    static BufferedImage paint(BufferedImage source, List<Marker> markers) {
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(source.getWidth(), source.getHeight()));
        int w = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(source.getHeight() * scale));

        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.drawImage(source, 0, 0, w, h, null);

            int r = Math.max(7, (int) Math.round(Math.min(w, h) * 0.025));
            BasicStroke border = new BasicStroke(Math.max(1.5f, r / 5f));
            BasicStroke box = new BasicStroke(Math.max(1.2f, r / 6f));
            for (Marker m : markers) {
                double cx = m.x() * w;
                double cy = m.y() * h;
                if (m.number() <= 0) { // a spot the patient could pick but didn't: an empty box, as on paper
                    double side = r * 1.3;
                    g.setColor(Color.WHITE);
                    g.fill(new Rectangle2D.Double(cx - side / 2, cy - side / 2, side, side));
                    g.setColor(BOX);
                    g.setStroke(box);
                    g.draw(new Rectangle2D.Double(cx - side / 2, cy - side / 2, side, side));
                    continue;
                }
                Ellipse2D dot = new Ellipse2D.Double(cx - r, cy - r, 2.0 * r, 2.0 * r);
                g.setColor(MARKER);
                g.fill(dot);
                g.setColor(Color.WHITE);
                g.setStroke(border);
                g.draw(dot);
                drawNumber(g, m.number(), cx, cy, r);
            }
        } finally {
            g.dispose();
        }
        return out;
    }

    static void drawNumber(Graphics2D g, int number, double cx, double cy, double r) {
        String digits = Integer.toString(Math.max(0, number));
        double height = r * 1.05;
        double width = height * 0.55;
        double gap = width * 0.4;
        double total = digits.length() * width + (digits.length() - 1) * gap;
        double room = r * 1.45;
        if (total > room) {
            double k = room / total;
            height *= k;
            width *= k;
            gap *= k;
            total = room;
        }
        g.setStroke(new BasicStroke((float) Math.max(1.2, height / 6.5), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double x = cx - total / 2;
        double top = cy - height / 2;
        for (int i = 0; i < digits.length(); i++) {
            digit(g, DIGITS[digits.charAt(i) - '0'], x, top, width, height);
            x += width + gap;
        }
    }

    private static void digit(Graphics2D g, int segments, double x, double y, double w, double h) {
        double right = x + w;
        double mid = y + h / 2;
        double bottom = y + h;
        if ((segments & 1) != 0) g.draw(new Line2D.Double(x, y, right, y));
        if ((segments & 2) != 0) g.draw(new Line2D.Double(right, y, right, mid));
        if ((segments & 4) != 0) g.draw(new Line2D.Double(right, mid, right, bottom));
        if ((segments & 8) != 0) g.draw(new Line2D.Double(x, bottom, right, bottom));
        if ((segments & 16) != 0) g.draw(new Line2D.Double(x, mid, x, bottom));
        if ((segments & 32) != 0) g.draw(new Line2D.Double(x, y, x, mid));
        if ((segments & 64) != 0) g.draw(new Line2D.Double(x, mid, right, mid));
    }
}
