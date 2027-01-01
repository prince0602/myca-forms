package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.DiagramConfig;
import com.mynx.myca500.patient_forms.dto.FieldConfig;
import com.mynx.myca500.patient_forms.dto.FormFieldDto;
import com.mynx.myca500.patient_forms.enums.FieldType;
import com.mynx.myca500.patient_forms.enums.InputFormat;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Shared fixtures for the PDF tests. */
final class PdfTestSupport {

    private PdfTestSupport() {
    }

    /** Mirrors Spring Boot's Thymeleaf setup (classpath templates/, .html, HTML mode, SpEL). */
    static TemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    static String text(byte[] pdf) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc).replaceAll("[\\s\\u00A0]+", " "); // line wrapping is layout, not content
        }
    }

    /** Where a printed text starts and ends, in pt from the top-left of its page. */
    record Spot(float x, float y, float right) {
    }

    /** The one place where {@code wanted} is printed on a single line; fails when it wraps or is missing. */
    static Spot find(byte[] pdf, String wanted) throws IOException {
        List<Spot> found = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper() {
                private final List<TextPosition> line = new ArrayList<>();

                @Override
                protected void writeString(String text, List<TextPosition> positions) {
                    line.addAll(positions);
                }

                @Override
                protected void writeWordSeparator() {
                    // the gap between two words of different cells; spaces inside a text are positions of their own
                }

                @Override
                protected void writeLineSeparator() {
                    flush();
                }

                @Override
                protected void endPage(PDPage page) {
                    flush();
                }

                private void flush() {
                    StringBuilder text = new StringBuilder();
                    List<TextPosition> chars = new ArrayList<>();
                    for (TextPosition p : line) {
                        if (p.getUnicode().replace('\u00A0', ' ').isBlank()) continue;
                        text.append(p.getUnicode());
                        for (int i = 0; i < p.getUnicode().length(); i++) chars.add(p);
                    }
                    String key = wanted.replaceAll("\\s+", "");
                    for (int at = text.indexOf(key); at >= 0; at = text.indexOf(key, at + 1)) {
                        TextPosition first = chars.get(at);
                        TextPosition last = chars.get(at + key.length() - 1);
                        found.add(new Spot(first.getXDirAdj(), first.getYDirAdj(), last.getXDirAdj() + last.getWidthDirAdj()));
                    }
                    line.clear();
                }
            };
            stripper.setSortByPosition(true);
            stripper.getText(doc);
        }
        if (found.size() != 1) throw new AssertionError("'" + wanted + "' printed on one line " + found.size() + " times");
        return found.get(0);
    }

    /** The x (pt) at which each printed line of text starts, footer excluded; blank boxes don't count as text. */
    static List<Float> lineStarts(byte[] pdf) throws IOException {
        java.util.Map<Integer, Float> starts = new java.util.TreeMap<>();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition p) {
                    if (p.getUnicode().replace('\u00A0', ' ').isBlank() || p.getYDirAdj() > 750) return;
                    starts.merge(Math.round(p.getYDirAdj()), p.getXDirAdj(), Math::min);
                }
            }.getText(doc);
        }
        return List.copyOf(starts.values());
    }

    static int images(byte[] pdf) throws IOException {
        int count = 0;
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            for (org.apache.pdfbox.pdmodel.PDPage page : doc.getPages()) {
                for (org.apache.pdfbox.cos.COSName name : page.getResources().getXObjectNames()) {
                    if (page.getResources().isImageXObject(name)) count++;
                }
            }
        }
        return count;
    }

    static String pageText(byte[] pdf, int page) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            return stripper.getText(doc);
        }
    }

    static int pages(byte[] pdf) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return doc.getNumberOfPages();
        }
    }

    static FormFieldDto field(String id, FieldType type, String label, FieldConfig config, List<FormFieldDto> children) {
        return new FormFieldDto(id, id, type, label, false, config, children);
    }

    static FormFieldDto tab(FormFieldDto... children) {
        return field("tab", FieldType.TAB, "Tab", FieldConfig.empty(), List.of(children));
    }

    static FieldConfig fileInput() {
        return new FieldConfig(null, "", null, InputFormat.FILE, List.of(), null, null, null, null, null);
    }

    static FieldConfig diagram(DiagramConfig diagram) {
        return FieldConfig.empty().withDiagram(diagram);
    }

    static BufferedImage whiteImage(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.dispose();
        return img;
    }

    static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** A real PDF with the given pages, e.g. {@code PDRectangle.A4} or a landscape rectangle. */
    static byte[] pdf(PDRectangle... pages) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (PDRectangle size : pages) doc.addPage(new PDPage(size));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }
}
