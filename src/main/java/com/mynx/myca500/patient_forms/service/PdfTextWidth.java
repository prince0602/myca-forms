package com.mynx.myca500.patient_forms.service;

import com.lowagie.text.DocumentException;
import com.lowagie.text.pdf.BaseFont;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Measures text in the fonts the response PDF is printed in, so a row can be laid out before Flying Saucer sees it.
 * Widths are in CSS px.
 */
final class PdfTextWidth {

    private static final Pattern SIZE = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(px|pt|em|rem|%)?");
    private static final double BODY_PX = 14;

    /** The font a piece of text inherits or sets: what decides its width. */
    record Font(boolean carlito, boolean bold, double px) {

        static final Font BODY = new Font(false, false, BODY_PX);

        Font heading(double em) { return new Font(carlito, true, px * em); }

        /** This font with the overrides of a form-builder style map (camelCase or kebab-case keys). */
        Font with(Map<String, Object> style) {
            if (style == null) return this;
            Object family = either(style, "fontFamily", "font-family");
            Object weight = either(style, "fontWeight", "font-weight");
            Object size = either(style, "fontSize", "font-size");
            return new Font(family == null ? carlito : isCarlito(String.valueOf(family)),
                    weight == null ? bold : isBold(String.valueOf(weight).trim()),
                    size == null ? px : size(String.valueOf(size).trim()));
        }

        double width(String text) {
            return text == null || text.isEmpty() ? 0 : baseFont().getWidthPoint(text, (float) px);
        }

        private BaseFont baseFont() {
            try { // BaseFont caches the fonts it has loaded
                if (carlito) {
                    return BaseFont.createFont(bold ? "fonts/Carlito-Bold.ttf" : "fonts/Carlito-Regular.ttf",
                            BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                }
                return BaseFont.createFont(bold ? BaseFont.HELVETICA_BOLD : BaseFont.HELVETICA,
                        BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (DocumentException e) {
                throw new IllegalStateException(e);
            }
        }

        private double size(String value) {
            Matcher m = SIZE.matcher(value);
            if (!m.matches()) return px;
            double n = Double.parseDouble(m.group(1));
            return switch (m.group(2) == null ? "px" : m.group(2)) {
                case "pt" -> n * 4 / 3;
                case "em" -> n * px;
                case "rem" -> n * 16;
                case "%" -> n * px / 100;
                default -> n;
            };
        }

        private static boolean isCarlito(String family) {
            String f = family.toLowerCase(Locale.ROOT);
            return f.contains("calibri") || f.contains("carlito");
        }

        private static boolean isBold(String weight) {
            if (weight.startsWith("bold")) return true;
            try {
                return Double.parseDouble(weight) >= 600;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        private static Object either(Map<String, Object> style, String a, String b) {
            Object v = style.get(a);
            return v != null ? v : style.get(b);
        }
    }

    private PdfTextWidth() {
    }
}
