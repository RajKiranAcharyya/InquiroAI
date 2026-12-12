package com.inquiroai.service;

import com.inquiroai.dto.DocumentUnit;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;

/**
 * Extracts text units with provenance metadata from PDF, DOCX, and PPTX documents.
 */
@Service
public class DocumentExtractorService {

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(".pdf", ".docx", ".pptx");

    public record UploadedFileData(String name, byte[] bytes) {
    }

    public String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "untitled";
        }
        String normalized = originalFilename.replace('\\', '/');
        String baseName = Path.of(normalized).getFileName().toString().trim();
        return baseName.isEmpty() ? "untitled" : baseName;
    }

    public void validateSupportedExtension(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        int dotIndex = lower.lastIndexOf('.');
        String extension = dotIndex >= 0 ? lower.substring(dotIndex) : "";
        if (!SUPPORTED_EXTENSIONS.contains(extension)) {
            throw new BadRequestException(
                    "Unsupported file type for '" + filename + "'. Upload PDF, DOCX, or PPTX files."
            );
        }
    }

    public List<DocumentUnit> extractTextFromFiles(List<UploadedFileData> files) {
        List<DocumentUnit> units = new ArrayList<>();
        for (UploadedFileData file : files) {
            String filename = sanitizeFilename(file.name());
            validateSupportedExtension(filename);
            String lower = filename.toLowerCase(Locale.ROOT);
            try {
                if (lower.endsWith(".pdf")) {
                    units.addAll(extractFromPdf(filename, file.bytes()));
                } else if (lower.endsWith(".docx")) {
                    units.addAll(extractFromDocx(filename, file.bytes()));
                } else if (lower.endsWith(".pptx")) {
                    units.addAll(extractFromPptx(filename, file.bytes()));
                }
            } catch (BadRequestException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new BadRequestException("Failed to read '" + filename + "': " + ex.getMessage(), ex);
            }
        }
        return units;
    }

    private List<DocumentUnit> extractFromPdf(String filename, byte[] bytes) throws IOException {
        List<DocumentUnit> units = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            int totalPages = document.getNumberOfPages();
            for (int page = 1; page <= totalPages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = normalizeText(stripper.getText(document));
                if (!text.isEmpty()) {
                    units.add(new DocumentUnit(filename, "page " + page, text));
                }
            }
        }
        return units;
    }

    private List<DocumentUnit> extractFromDocx(String filename, byte[] bytes) throws IOException {
        List<DocumentUnit> units = new ArrayList<>();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            int paragraphNumber = 0;
            for (XWPFParagraph paragraph : document.getParagraphs()) {
                paragraphNumber++;
                String text = normalizeText(paragraph.getText());
                if (!text.isEmpty()) {
                    units.add(new DocumentUnit(filename, "paragraph " + paragraphNumber, text));
                }
            }

            int tableNumber = 0;
            for (XWPFTable table : document.getTables()) {
                tableNumber++;
                int rowNumber = 0;
                for (XWPFTableRow row : table.getRows()) {
                    rowNumber++;
                    List<String> cellTexts = row.getTableCells().stream()
                            .map(cell -> normalizeText(cell.getText()))
                            .toList();
                    boolean hasContent = cellTexts.stream().anyMatch(cell -> !cell.isEmpty());
                    if (hasContent) {
                        String joined = String.join(" | ", cellTexts).trim();
                        units.add(new DocumentUnit(
                                filename,
                                "table " + tableNumber + ", row " + rowNumber,
                                joined
                        ));
                    }
                }
            }
        }
        return units;
    }

    private List<DocumentUnit> extractFromPptx(String filename, byte[] bytes) throws IOException {
        List<DocumentUnit> units = new ArrayList<>();
        try (XMLSlideShow presentation = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            int slideNumber = 0;
            for (XSLFSlide slide : presentation.getSlides()) {
                slideNumber++;
                List<String> slideTexts = new ArrayList<>();
                collectShapeTexts(slide.getShapes(), slideTexts);
                if (!slideTexts.isEmpty()) {
                    units.add(new DocumentUnit(
                            filename,
                            "slide " + slideNumber,
                            String.join("\n", slideTexts)
                    ));
                }
            }
        }
        return units;
    }

    private void collectShapeTexts(List<XSLFShape> shapes, List<String> collector) {
        for (XSLFShape shape : shapes) {
            if (shape instanceof XSLFTextShape textShape) {
                String text = normalizeText(textShape.getText());
                if (!text.isEmpty()) {
                    collector.add(text);
                }
            } else if (shape instanceof XSLFTable table) {
                for (XSLFTableRow row : table.getRows()) {
                    List<String> cellTexts = row.getCells().stream()
                            .map(XSLFTableCell::getText)
                            .map(DocumentExtractorService::normalizeText)
                            .toList();
                    if (cellTexts.stream().anyMatch(text -> !text.isEmpty())) {
                        collector.add(cellTexts.stream().collect(Collectors.joining(" | ")).trim());
                    }
                }
            } else if (shape instanceof XSLFGroupShape group) {
                collectShapeTexts(group.getShapes(), collector);
            }
        }
    }

    private static String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n").replace('\r', '\n').trim();
    }
}
