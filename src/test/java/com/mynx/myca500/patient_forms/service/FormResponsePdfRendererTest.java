package com.mynx.myca500.patient_forms.service;

import com.mynx.myca500.patient_forms.dto.DiagramConfig;
import com.mynx.myca500.patient_forms.dto.DiagramPoint;
import com.mynx.myca500.patient_forms.dto.DocumentBlock;
import com.mynx.myca500.patient_forms.dto.DocumentContent;
import com.mynx.myca500.patient_forms.dto.DocumentFieldRef;
import com.mynx.myca500.patient_forms.dto.DocumentText;
import com.mynx.myca500.patient_forms.dto.FieldConfig;
import com.mynx.myca500.patient_forms.dto.FieldOption;
import com.mynx.myca500.patient_forms.dto.FormFieldDto;
import com.mynx.myca500.patient_forms.dto.TableColumn;
import com.mynx.myca500.patient_forms.enums.BlockTag;
import com.mynx.myca500.patient_forms.enums.ColumnType;
import com.mynx.myca500.patient_forms.enums.FieldType;
import com.mynx.myca500.patient_forms.enums.InputFormat;
import com.mynx.myca500.patient_forms.service.FormResponsePdfRenderer.Attachment;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.mynx.myca500.patient_forms.service.PdfTestSupport.diagram;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.field;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.fileInput;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.find;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.png;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.tab;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.text;
import static com.mynx.myca500.patient_forms.service.PdfTestSupport.whiteImage;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FormResponsePdfRendererTest {

    static final String SIGNATURE_KEY = "public-uploads/sf-1/sig.png";
    static final String PDF_UPLOAD_KEY = "public-uploads/sf-1/insurance.pdf";

    FormResponsePdfRenderer renderer = new FormResponsePdfRenderer(PdfTestSupport.engine());

    static final class FakeAssets implements FormResponsePdfRenderer.Assets {
        final List<String> requested = new ArrayList<>();
        Attachment pdfVerdict = Attachment.included(3);
        BufferedImage diagramImage = whiteImage(200, 400);

        @Override
        public String image(String key) {
            requested.add(key);
            try {
                return SIGNATURE_KEY.equals(key)
                        ? "data:image/png;base64," + Base64.getEncoder().encodeToString(png(whiteImage(20, 10)))
                        : null;
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public BufferedImage diagram(String name) { return "body.png".equals(name) ? diagramImage : null; }

        @Override
        public Attachment attachment(String key) {
            requested.add(key);
            return key.endsWith(".pdf") ? pdfVerdict : null;
        }
    }

    @Test
    void rendersEveryFieldTypeWithHumanReadableValues() throws IOException {
        FakeAssets assets = new FakeAssets();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        List<String> appended = renderer.render(source(), assets, out);

        byte[] pdf = out.toByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        String text = text(pdf);
        assertThat(text)
                .doesNotContain("Intake Form", "Before your visit", "Submitted by", "Form version") // no header: the form starts the page
                .contains("Option One", "Option Two")            // every option printed, by label not id
                .contains("Red", "Blue")
                .contains("Jan 5, 2026")                         // ISO date made readable
                .contains("Medication", "Aspirin")               // table cells
                .contains("Attachment 1 (insurance.pdf, 3 pages) is appended after the form.")
                .contains("I, Full name Jane Doe , consent to treatment.") // referenced field printed in place with its label
                .contains("Please answer honestly.")             // free text
                .doesNotContain("opt-2", "DROP_ME")
                .doesNotContain("Personal details");             // tabs become page breaks, not headings
        assertThat(text.split("Jane Doe", -1)).hasSize(2); // printed where the document references it, never repeated
        assertThat(appended).containsExactly(PDF_UPLOAD_KEY);
        assertThat(assets.requested).contains(SIGNATURE_KEY, PDF_UPLOAD_KEY);
    }

    @Test
    void rejectedAttachmentIsListedWithItsReasonAndNotAppended() throws IOException {
        FakeAssets assets = new FakeAssets();
        assets.pdfVerdict = Attachment.rejected("it is password-protected or encrypted");
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        List<String> appended = renderer.render(source(), assets, out);

        assertThat(appended).isEmpty();
        assertThat(text(out.toByteArray())).contains(
                "Attached file: insurance.pdf. Not included in this PDF: it is password-protected or encrypted.");
    }

    @Test
    void bodyDiagramIsDrawnWithNumberedLegendKeepingEveryLabel() throws IOException {
        DiagramConfig d = new DiagramConfig("body.png", List.of(
                new DiagramPoint("pt-neck", "Neck", 0.5, 0.12),
                new DiagramPoint("pt-back", "Lower back", 0.5, 0.48),
                new DiagramPoint("pt-bad", "Legacy point", 37.0, 120.0)));
        FormFieldDto pain = field("pain", FieldType.BODY_DIAGRAM, "Where does it hurt?", diagram(d), List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(tab(pain)),
                Map.of("pain", List.of("pt-back", "pt-bad"))), new FakeAssets(), out);

        String text = text(out.toByteArray());
        assertThat(text).contains("Where does it hurt?", "1. Lower back", "2. Legacy point (position not shown)")
                .doesNotContain("Neck");
        assertThat(PdfTestSupport.images(out.toByteArray())).isEqualTo(1); // the painted diagram is embedded
    }

    @Test
    void bodyDiagramWithoutImageFallsBackToLabels() throws IOException {
        DiagramConfig d = new DiagramConfig("missing.png", List.of(new DiagramPoint("pt-neck", "Neck", 0.5, 0.1)));
        FormFieldDto pain = field("pain", FieldType.BODY_DIAGRAM, "Pain", diagram(d), List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(tab(pain)),
                Map.of("pain", List.of("pt-neck"))), new FakeAssets(), out);

        assertThat(text(out.toByteArray())).contains("Pain", "Neck").doesNotContain("1. Neck");
    }

    @Test
    void diagramIsFittedKeepingItsAspectRatio() {
        assertThat(FormResponsePdfRenderer.fitStyle(200, 400)).isEqualTo("width: 50.0mm; height: 100.0mm;");
        assertThat(FormResponsePdfRenderer.fitStyle(1000, 500)).isEqualTo("width: 120.0mm; height: 60.0mm;");
    }

    @Test
    void stripsCharactersIllegalInXmlInsteadOfFailing() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FormFieldDto name = field("name", FieldType.INPUT, "Name", FieldConfig.empty(), List.of());

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(tab(name)),
                Map.of("name", "Ja\u0000ne\u0007")), new FakeAssets(), out);

        assertThat(text(out.toByteArray())).contains("Jane");
    }

    @Test
    void blocksFollowTheFormWithAnswersAsRunsAndTabsAsPageBreaks() throws IOException {
        FormFieldDto name = field("n", FieldType.INPUT, "Name", FieldConfig.empty(), List.of());
        FormFieldDto pick = field("c", FieldType.RADIO, "Pick", config(null, "", InputFormat.PLAIN,
                List.of(new FieldOption("a", "Alpha"), new FieldOption("b", "Beta")), null), List.of());
        FormFieldDto empty = field("tab-empty", FieldType.TAB, "Nothing here", FieldConfig.empty(), List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1,
                List.of(tab(name), empty, tab(pick)), Map.of("n", "Ann", "c", "b")), new FakeAssets(), out);

        byte[] pdf = out.toByteArray();
        assertThat(PdfTestSupport.pages(pdf)).isEqualTo(2); // the empty tab adds no blank page
        assertThat(text(pdf)).contains("Name Ann", "Alpha X Beta");
    }

    @Test
    void diagramNextToTablesInOneBlockPrintsAsAPair() throws IOException {
        DiagramConfig d = new DiagramConfig("body.png", List.of(new DiagramPoint("pt-1", "Knee", 0.5, 0.8)));
        FormFieldDto pain = field("pain", FieldType.BODY_DIAGRAM, "Pain", diagram(d), List.of());
        FormFieldDto meds = field("meds", FieldType.TABLE, "Meds", config(null, "", InputFormat.PLAIN, List.of(),
                List.of(new TableColumn("m", "Medication", ColumnType.TEXT))), List.of());
        FormFieldDto doc = field("doc", FieldType.DOCUMENT, "", config(new DocumentContent(List.of(
                new DocumentBlock(BlockTag.P, null, null, null, List.of(
                        new DocumentFieldRef("pain", null), new DocumentText(" ", null),
                        new DocumentFieldRef("meds", null))))), "", InputFormat.PLAIN, List.of(), null), List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(tab(doc, pain, meds)),
                Map.of("pain", List.of("pt-1"), "meds", List.of(Map.of("m", "Ibuprofen")))), new FakeAssets(), out);

        String text = text(out.toByteArray());
        assertThat(text).contains("Pain", "1. Knee", "Meds", "Medication", "Ibuprofen");
        assertThat(text.split("Ibuprofen", -1)).hasSize(2); // printed once, where the document references it
    }

    @Test
    void cssKeepsOnlySafeWhitelistedProperties() {
        Map<String, Object> style = new LinkedHashMap<>();
        style.put("fontSize", 14);
        style.put("text-align", "center");
        style.put("lineHeight", 1.5);
        style.put("backgroundColor", "#fef3c7");
        style.put("background", "url(http://169.254.169.254/)");
        style.put("color", "red; display: none");
        style.put("position", "absolute");
        assertThat(FormResponsePdfRenderer.css(style))
                .isEqualTo("font-size: 14px; text-align: center; line-height: 1.5; background-color: #fef3c7;");
        assertThat(FormResponsePdfRenderer.css(Map.of("display", "flex"))).isNull();
    }

    @Test
    void documentReferencesResolveByFieldNameWhileAnswersAreKeyedById() throws IOException {
        // what the form builder saves: refs carry the field's name, answers use its id
        FormFieldDto name = new FormFieldDto("fld-1", "patient-name-1", FieldType.INPUT, "Name:", false,
                FieldConfig.empty(), List.of());
        FormFieldDto dob = new FormFieldDto("fld-2", "date-of-birth-2", FieldType.DATE, "Date of Birth:", false,
                FieldConfig.empty(), List.of());
        Map<String, Object> flex = Map.of("display", "flex", "lineHeight", "2", "justifyContent", "space-between");
        FormFieldDto doc = new FormFieldDto("fld-doc", "doc", FieldType.DOCUMENT, "", false, config(new DocumentContent(List.of(
                new DocumentBlock(BlockTag.P, null, null, flex, List.of(
                        new DocumentFieldRef("patient-name-1", Map.of("width", "42.2%")),
                        new DocumentFieldRef("date-of-birth-2", Map.of("width", "18.2%")))))),
                "", InputFormat.PLAIN, List.of(), null), List.of(name, dob));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(doc),
                Map.of("fld-1", "Maria Garcia", "fld-2", "1990-04-12")), new FakeAssets(), out);

        String text = text(out.toByteArray());
        assertThat(text).contains("Name: Maria Garcia Date of Birth: Apr 12, 1990"); // one row, side by side
        assertThat(text.split("Maria Garcia", -1)).hasSize(2); // not repeated after the document
    }

    @Test
    void diagramPointsStoredAsPercentagesAreDrawn() throws IOException {
        DiagramConfig d = new DiagramConfig("body.png", List.of(
                new DiagramPoint("pt-1", "Knee", 50.0, 80.0), new DiagramPoint("pt-2", "Neck", 50.0, 10.0)));
        FormFieldDto pain = field("pain", FieldType.BODY_DIAGRAM, "Pain", diagram(d), List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(tab(pain)),
                Map.of("pain", List.of("pt-1"))), new FakeAssets(), out);

        assertThat(text(out.toByteArray())).contains("1. Knee").doesNotContain("position not shown", "Neck");
    }

    @Test
    void pageBreakRuleStartsANewPageAndPlainRulesDoNot() throws IOException {
        FormFieldDto doc = field("doc", FieldType.DOCUMENT, "", config(new DocumentContent(List.of(
                new DocumentBlock(BlockTag.H1, null, null, null, List.of(new DocumentText("DEMOGRAPHICS", null))),
                new DocumentBlock(BlockTag.P, null, null, null, List.of()), // spacer before the break: dropped
                new DocumentBlock(BlockTag.HR, null, "page-break", null, null),
                new DocumentBlock(BlockTag.H1, null, null, null, List.of(new DocumentText("CONSENT", null))),
                new DocumentBlock(BlockTag.HR, null, null, null, null),
                new DocumentBlock(BlockTag.P, null, null, null, List.of(new DocumentText("same page", null))))),
                "", InputFormat.PLAIN, List.of(), null), List.of());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(doc), Map.of()),
                new FakeAssets(), out);

        assertThat(PdfTestSupport.pages(out.toByteArray())).isEqualTo(2);
    }

    @Test
    void wideCheckboxListPrintsAsAlignedColumnsAndUnansweredFieldsAsBlankLines() throws IOException {
        FormFieldDto history = new FormFieldDto("fld-h", "history-1", FieldType.CHECKBOX, "", false,
                config(null, "", InputFormat.PLAIN, List.of(new FieldOption("a", "Headaches"),
                        new FieldOption("b", "Migraines"), new FieldOption("c", "Anxiety"), new FieldOption("d", "Nervous")),
                        null), List.of());
        FormFieldDto other = new FormFieldDto("fld-o", "other-2", FieldType.INPUT, "Other:", false,
                FieldConfig.empty(), List.of());
        FormFieldDto doc = new FormFieldDto("fld-doc", "doc", FieldType.DOCUMENT, "", false, config(new DocumentContent(List.of(
                new DocumentBlock(BlockTag.P, null, null, Map.of("display", "flex"), List.of(
                        new DocumentFieldRef("history-1", Map.of("width", "98.3%")))),
                new DocumentBlock(BlockTag.P, null, null, Map.of("display", "flex"), List.of(
                        new DocumentFieldRef("other-2", Map.of("width", "50%")))))),
                "", InputFormat.PLAIN, List.of(), null), List.of(history, other));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(doc),
                Map.of("fld-h", List.of("b", "d"))), new FakeAssets(), out);

        assertThat(text(out.toByteArray())).contains("Headaches X Migraines Anxiety X Nervous", "Other:")
                .doesNotContain("—");
    }

    @Test
    void fieldsShareTheWholeLineInProportionToTheirWidths() throws IOException {
        byte[] pdf = renderRows(Map.of(), flexRow(item("name", FieldType.INPUT, "Name:", "42.2%"),
                item("doi", FieldType.DATE, "DOI:", "18.2%"), item("date", FieldType.DATE, "Date:", "16.9%")));

        // as the builder's "flex: n 1 0": 736px less two 8px gaps, split 42.2 : 18.2 : 16.9, labels included
        double unit = (736 - 16) / (42.2 + 18.2 + 16.9) * 0.75; // pt
        float left = find(pdf, "Name:").x();
        assertThat(find(pdf, "DOI:").x() - left).isCloseTo((float) (42.2 * unit + 6), within(2f));
        assertThat(find(pdf, "Date:").x() - left).isCloseTo((float) (60.4 * unit + 12), within(2f));
    }

    @Test
    void labelAndOptionsStayOnOneLineWhenTheirShareIsTooSmall() throws IOException {
        byte[] pdf = renderRows(Map.of("explain", "Knee", "date", "2026-12-07"), flexRow(
                item("surgeries", FieldType.RADIO, "Have you had any surgeries?", "19.3%", "YES", "NO"),
                item("explain", FieldType.INPUT, "If yes please explain:", "18.8%"),
                item("date", FieldType.DATE, "Date:", "17.7%")));

        PdfTestSupport.Spot question = find(pdf, "Have you had any surgeries?"); // one line, not squeezed into its share
        PdfTestSupport.Spot yes = find(pdf, "YES");
        assertThat(yes.x()).isGreaterThan(question.right());
        for (String onTheSameLine : List.of("YES", "NO", "If yes please explain:", "Date:")) {
            assertThat(find(pdf, onTheSameLine).y()).as(onTheSameLine).isCloseTo(question.y(), within(3f));
        }
        assertThat(find(pdf, "Knee").x() - find(pdf, "If yes please explain:").right()).isBetween(0f, 10f);
    }

    @Test
    void crowdedRowWrapsItsLongestLabelOnceAndStaysOnOneLine() throws IOException {
        byte[] pdf = renderRows(Map.of(), flexRow(
                item("employed", FieldType.RADIO, "Are you Employed:", "8.2%", "YES", "NO"),
                item("title", FieldType.INPUT, "Title:", "11.6%"),
                item("missed", FieldType.RADIO, "Have you missed work due to this injury?", "8.0%", "Nope", "Yep"),
                item("days", FieldType.INPUT, "# of days?", "11.6%")));

        PdfTestSupport.Spot first = find(pdf, "Have you missed work");
        PdfTestSupport.Spot second = find(pdf, "due to this injury?");
        assertThat(second.x()).isCloseTo(first.x(), within(1f));
        assertThat(second.y()).isGreaterThan(first.y());
        float line = find(pdf, "Are you Employed:").y();
        for (String s : List.of("YES", "NO", "Title:", "Nope", "Yep", "# of days?")) {
            assertThat(find(pdf, s).y()).as(s).isCloseTo(line, within(3f));
        }
    }

    @Test
    void rowThatCannotFitContinuesOnTheNextLineInsideThePage() throws IOException {
        byte[] pdf = renderRows(Map.of(), flexRow(
                item("a", FieldType.RADIO, "First:", "40%", "Alpha option text", "Bravo option text", "Charlie option text"),
                item("b", FieldType.RADIO, "Second:", "40%", "Delta option text", "Echo option text", "Foxtrot option text")));

        assertThat(find(pdf, "Second:").y()).isGreaterThan(find(pdf, "First:").y() + 10);
        assertThat(find(pdf, "Second:").x()).isCloseTo(find(pdf, "First:").x(), within(1f));
        assertThat(find(pdf, "Foxtrot option text").right()).isLessThan(612 - 30);
    }

    @Test
    void rowSplitOverTwoLinesKeepsItsLabelsUnwrapped() throws IOException {
        byte[] pdf = renderRows(Map.of("title", "Shift Supervisor"), flexRow(
                item("employed", FieldType.RADIO, "Are you Employed:", "8.2%", "YES", "NO"),
                item("title", FieldType.INPUT, "Title:", "11.6%"),
                item("missed", FieldType.RADIO, "Have you missed work due to this injury?", "8.0%", "Nope", "Yep"),
                item("days", FieldType.INPUT, "# of days?", "11.6%")));

        float first = find(pdf, "Are you Employed:").y();
        float second = find(pdf, "Have you missed work due to this injury?").y();
        assertThat(second).isGreaterThan(first + 10);
        assertThat(find(pdf, "Title:").y()).isCloseTo(first, within(3f));
        assertThat(find(pdf, "# of days?").y()).isCloseTo(second, within(3f));
    }

    @Test
    void headingMovesToTheNextPageTogetherWithItsDiagram() throws IOException {
        DiagramConfig d = new DiagramConfig("body.png", List.of(new DiagramPoint("pt-1", "Knee", 0.5, 0.8)));
        FormFieldDto car = field("car", FieldType.BODY_DIAGRAM, "", diagram(d), List.of());
        List<DocumentBlock> blocks = new ArrayList<>();
        for (int i = 0; i < 38; i++) {
            blocks.add(new DocumentBlock(BlockTag.P, null, null, null, List.of(new DocumentText("line " + i, null))));
        }
        blocks.add(new DocumentBlock(BlockTag.P, null, null, null, List.of(new DocumentText("DAILY ACTIVITIES", null))));
        blocks.add(new DocumentBlock(BlockTag.P, null, null, null, List.of(new DocumentFieldRef("car", null))));
        FormFieldDto doc = field("doc", FieldType.DOCUMENT, "",
                config(new DocumentContent(blocks), "", InputFormat.PLAIN, List.of(), null), List.of(car));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(doc), Map.of()),
                new FakeAssets(), out);

        byte[] pdf = out.toByteArray();
        assertThat(PdfTestSupport.pages(pdf)).isEqualTo(2);
        assertThat(PdfTestSupport.pageText(pdf, 1)).contains("line 37").doesNotContain("DAILY ACTIVITIES");
        assertThat(PdfTestSupport.pageText(pdf, 2)).contains("DAILY ACTIVITIES");
    }

    @Test
    void checklistLinesShareTheirColumnsAndLongOptionsStayOnOneLine() throws IOException {
        byte[] pdf = renderRows(Map.of(),
                flexRow(item("r1", FieldType.CHECKBOX, "", "98.3%", "Headaches", "Migraines", "Fainting", "Anxiety")),
                flexRow(item("r2", FieldType.CHECKBOX, "", "98.3%",
                        "Hand pain", "Foot pain", "Pins/needles in arms & legs", "Finger pain")),
                flexRow(item("r3", FieldType.CHECKBOX, "", "98.3%",
                        "Gallbladder", "Irritable bowel syndrome", "Kidney disorder", "Heartburn")));

        List<List<String>> columns = List.of(List.of("Headaches", "Hand pain", "Gallbladder"),
                List.of("Migraines", "Foot pain", "Irritable bowel syndrome"),
                List.of("Fainting", "Pins/needles in arms & legs", "Kidney disorder"),
                List.of("Anxiety", "Finger pain", "Heartburn"));
        for (List<String> column : columns) {
            float x = find(pdf, column.get(0)).x();
            for (String option : column) assertThat(find(pdf, option).x()).as(option).isCloseTo(x, within(0.5f));
        }
    }

    @Test
    void wideFieldWithTwoOptionsSpreadsThem() throws IOException {
        byte[] pdf = renderRows(Map.of(),
                flexRow(item("m", FieldType.CHECKBOX, "", "98.3%", "Metal/Screws", "Pacemaker")));

        assertThat(find(pdf, "Pacemaker").x() - find(pdf, "Metal/Screws").x()).isGreaterThan(200);
    }

    @Test
    void optionTooLongForItsLineWrapsUnderItsTextNotUnderTheBox() throws IOException {
        String filler = "and some more words that go on ".repeat(5);
        byte[] pdf = renderRows(Map.of(),
                flexRow(item("m", FieldType.CHECKBOX, "", "98.3%", "Start " + filler + "finish", "Short")));

        // the second line starts with a word of the option; every line of it starts at the same x
        float textX = find(pdf, "Start").x();
        assertThat(find(pdf, "Short").x()).isCloseTo(textX, within(0.5f));
        assertThat(PdfTestSupport.lineStarts(pdf)).filteredOn(x -> Math.abs(x - textX) < 0.5).hasSizeGreaterThanOrEqualTo(3);
        assertThat(PdfTestSupport.lineStarts(pdf)).allMatch(x -> x > textX - 0.5);
    }

    private record Item(FormFieldDto field, String width) {
    }

    private static Item item(String id, FieldType type, String label, String width, String... options) {
        List<FieldOption> list = java.util.Arrays.stream(options).map(o -> new FieldOption(o, o)).toList();
        return new Item(field(id, type, label, config(null, "", InputFormat.PLAIN, list, null), List.of()), width);
    }

    private static List<Item> flexRow(Item... items) { return List.of(items); }

    /** Prints each row as the form builder saves it: a flex paragraph referencing its fields. */
    @SafeVarargs
    private byte[] renderRows(Map<String, Object> answers, List<Item>... rows) throws IOException {
        List<DocumentBlock> blocks = new ArrayList<>();
        List<FormFieldDto> fields = new ArrayList<>();
        for (List<Item> row : rows) {
            blocks.add(new DocumentBlock(BlockTag.P, null, null,
                    Map.of("display", "flex", "lineHeight", "2", "justifyContent", "space-between"),
                    row.stream().<com.mynx.myca500.patient_forms.dto.DocumentInline>map(
                            i -> new DocumentFieldRef(i.field().name(), Map.of("width", i.width()))).toList()));
            row.forEach(i -> fields.add(i.field()));
        }
        FormFieldDto doc = field("doc", FieldType.DOCUMENT, "",
                config(new DocumentContent(blocks), "", InputFormat.PLAIN, List.of(), null), fields);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.render(new FormResponsePdfRenderer.Source("T", null, null, null, 1, List.of(doc), answers),
                new FakeAssets(), out);
        return out.toByteArray();
    }

    private static FormResponsePdfRenderer.Source source() {
        FieldConfig radio = config(null, "", InputFormat.PLAIN,
                List.of(new FieldOption("opt-1", "Option One"), new FieldOption("opt-2", "Option Two")), null);
        FieldConfig checkbox = config(null, "", InputFormat.PLAIN,
                List.of(new FieldOption("r", "Red"), new FieldOption("b", "Blue")), null);
        FieldConfig table = config(null, "", InputFormat.PLAIN, List.of(),
                List.of(new TableColumn("med", "Medication", ColumnType.TEXT),
                        new TableColumn("daily", "Daily", ColumnType.CHECKBOX)));
        FieldConfig document = config(new DocumentContent(List.of(
                new DocumentBlock(BlockTag.H2, null, null, null, List.of(new DocumentText("Consent", null))),
                new DocumentBlock(BlockTag.P, null, null, null, List.of(
                        new DocumentText("I, ", null),
                        new DocumentFieldRef("name", null),
                        new DocumentText(", consent to treatment.", null))),
                new DocumentBlock(BlockTag.HR, null, null, null, null))), "", InputFormat.PLAIN, List.of(), null);

        FormFieldDto personal = field("tab-1", FieldType.TAB, "Personal details", FieldConfig.empty(), List.of(
                field("free", FieldType.FREE_TEXT, "", config(null, "Please answer honestly.", InputFormat.PLAIN, List.of(), null), List.of()),
                field("name", FieldType.INPUT, "Full name", FieldConfig.empty(), List.of()),
                field("choice", FieldType.RADIO, "Choice", radio, List.of()),
                field("colors", FieldType.CHECKBOX, "Colors", checkbox, List.of()),
                field("dob", FieldType.DATE, "Date of birth", FieldConfig.empty(), List.of()),
                field("meds", FieldType.TABLE, "Medications", table, List.of()),
                field("insurance", FieldType.INPUT, "Insurance card", fileInput(), List.of()),
                field("doc", FieldType.DOCUMENT, "", document, List.of()),
                field("sig", FieldType.SIGNATURE, "Signature", FieldConfig.empty(), List.of())));

        Map<String, Object> answers = new LinkedHashMap<>();
        answers.put("name", "Jane Doe");
        answers.put("choice", "opt-2");
        answers.put("colors", List.of("r", "b"));
        answers.put("dob", "2026-01-05");
        answers.put("meds", List.of(Map.of("med", "Aspirin", "daily", true)));
        answers.put("insurance", PDF_UPLOAD_KEY);
        answers.put("sig", SIGNATURE_KEY);
        answers.put("DROP_ME", "not a field of this version");

        return new FormResponsePdfRenderer.Source("Intake Form", "Before your visit", "Jane Doe (jane@example.com)",
                Instant.parse("2026-11-28T10:15:00Z"), 3, List.of(personal), answers);
    }

    private static FieldConfig config(DocumentContent doc, String text, InputFormat format, List<FieldOption> options,
                                      List<TableColumn> columns) {
        return new FieldConfig(doc, text, null, format, options, columns, null, null, null, null);
    }
}
