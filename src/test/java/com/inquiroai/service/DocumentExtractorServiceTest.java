package com.inquiroai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.inquiroai.dto.DocumentUnit;
import com.inquiroai.service.DocumentExtractorService.UploadedFileData;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

class DocumentExtractorServiceTest {

    private final DocumentExtractorService extractor = new DocumentExtractorService();

    @Test
    void extractsPdfPagesDocxParagraphsAndTablesAndPptxSlides() throws Exception {
        byte[] pdfBytes = createSamplePdf("Page one NIST framework", "Page two recovery plan");
        byte[] docxBytes = createSampleDocx("Executive overview paragraph", "Metric", "99.9%");
        byte[] pptxBytes = createSamplePptx("Slide one quarterly roadmap");

        List<DocumentUnit> units = extractor.extractTextFromFiles(List.of(
                new UploadedFileData("folder/sample.pdf", pdfBytes),
                new UploadedFileData("report.docx", docxBytes),
                new UploadedFileData("deck.pptx", pptxBytes)
        ));

        assertThat(units).extracting(DocumentUnit::file)
                .containsExactly("sample.pdf", "sample.pdf", "report.docx", "report.docx", "deck.pptx");
        assertThat(units).extracting(DocumentUnit::source)
                .containsExactly("page 1", "page 2", "paragraph 1", "table 1, row 1", "slide 1");
        assertThat(units.get(0).text()).contains("NIST framework");
        assertThat(units.get(1).text()).contains("recovery plan");
        assertThat(units.get(2).text()).isEqualTo("Executive overview paragraph");
        assertThat(units.get(3).text()).isEqualTo("Metric | 99.9%");
        assertThat(units.get(4).text()).contains("quarterly roadmap");
        assertThat(units.get(4).text()).contains("Target | Q4");
    }

    @Test
    void rejectsUnsupportedExtensions() {
        assertThatThrownBy(() -> extractor.extractTextFromFiles(
                List.of(new UploadedFileData("notes.txt", "plain text".getBytes()))
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unsupported file type");
    }

    static byte[] createSamplePdf(String... pages) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String pageText : pages) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                    stream.beginText();
                    stream.setFont(font, 12);
                    stream.newLineAtOffset(50, 700);
                    stream.showText(pageText);
                    stream.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    static byte[] createSampleDocx(String paragraphText, String cell1, String cell2) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph paragraph = doc.createParagraph();
            paragraph.createRun().setText(paragraphText);
            XWPFTable table = doc.createTable(1, 2);
            table.getRow(0).getCell(0).setText(cell1);
            table.getRow(0).getCell(1).setText(cell2);
            doc.write(out);
            return out.toByteArray();
        }
    }

    static byte[] createSamplePptx(String slideText) throws Exception {
        try (XMLSlideShow ppt = new XMLSlideShow(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSLFSlide slide = ppt.createSlide();
            XSLFTextBox box = slide.createTextBox();
            box.setText(slideText);
            XSLFTable table = slide.createTable();
            XSLFTableRow row = table.addRow();
            row.addCell().setText("Target");
            row.addCell().setText("Q4");
            ppt.write(out);
            return out.toByteArray();
        }
    }
}
