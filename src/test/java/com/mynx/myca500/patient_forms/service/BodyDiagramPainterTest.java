package com.mynx.myca500.patient_forms.service;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

import static com.mynx.myca500.patient_forms.service.PdfTestSupport.whiteImage;
import static org.assertj.core.api.Assertions.assertThat;

class BodyDiagramPainterTest {

    @Test
    void markerIsDrawnAtTheFractionalCoordinate() {
        BufferedImage out = BodyDiagramPainter.paint(whiteImage(400, 800),
                List.of(new BodyDiagramPainter.Marker(1, 0.25, 0.75)));

        // Marker edge (inside the red disc, clear of the white digit) at (100, 600) ± radius 10.
        assertThat(isRed(out.getRGB(100 - 7, 600))).isTrue();
        assertThat(isRed(out.getRGB(300, 200))).isFalse();
    }

    @Test
    void positionsStayProportionalWhenTheImageIsDownscaled() {
        BufferedImage out = BodyDiagramPainter.paint(whiteImage(3200, 1600),
                List.of(new BodyDiagramPainter.Marker(1, 0.5, 0.5)));

        assertThat(out.getWidth()).isEqualTo(BodyDiagramPainter.MAX_SIDE);
        assertThat(out.getHeight()).isEqualTo(800);
        assertThat(isRed(out.getRGB(800 - 15, 400))).isTrue();
    }

    @Test
    void numbersAreDrawnInsideTheDiscWithoutAnyFont() {
        BufferedImage out = BodyDiagramPainter.paint(whiteImage(800, 800),
                List.of(new BodyDiagramPainter.Marker(8, 0.5, 0.5), new BodyDiagramPainter.Marker(128, 0.25, 0.25)));

        // r = 20: "8" lights its middle segment at the centre, its top segment 10 px above, and leaves the
        // gaps between segments red
        assertThat(isWhite(out.getRGB(400, 400))).isTrue();
        assertThat(isWhite(out.getRGB(400, 390))).isTrue();
        assertThat(isRed(out.getRGB(400, 395))).isTrue();
        // three digits still fit inside the disc: white strokes near the centre, red at the rim
        long white = 0;
        for (int x = 185; x <= 215; x++) for (int y = 190; y <= 210; y++) if (isWhite(out.getRGB(x, y))) white++;
        assertThat(white).isGreaterThan(20);
        assertThat(isRed(out.getRGB(200 - 17, 200))).isTrue();
        assertThat(isRed(out.getRGB(200 + 17, 200))).isTrue();
    }

    @Test
    void onlyNormalisedCoordinatesAreDrawable() {
        assertThat(BodyDiagramPainter.onImage(0.0, 1.0)).isTrue();
        assertThat(BodyDiagramPainter.onImage(1.2, 0.5)).isFalse();
        assertThat(BodyDiagramPainter.onImage(-0.1, 0.5)).isFalse();
        assertThat(BodyDiagramPainter.onImage(null, 0.5)).isFalse();
        assertThat(BodyDiagramPainter.onImage(Double.NaN, 0.5)).isFalse();
    }

    private static boolean isWhite(int rgb) {
        Color c = new Color(rgb);
        return c.getRed() > 220 && c.getGreen() > 220 && c.getBlue() > 220;
    }

    private static boolean isRed(int rgb) {
        Color c = new Color(rgb);
        return c.getRed() > 180 && c.getGreen() < 90 && c.getBlue() < 90;
    }
}
