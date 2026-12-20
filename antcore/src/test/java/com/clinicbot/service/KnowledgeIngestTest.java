package com.clinicbot.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeIngestTest {

    private final DocumentTextExtractor extractor = new DocumentTextExtractor(null, null);

    @Test
    void readsPdfAndWordText() throws Exception {
        ByteArrayOutputStream pdfOut = new ByteArrayOutputStream();
        PDDocument pdf = new PDDocument();
        PDPage page = new PDPage();
        pdf.addPage(page);
        PDPageContentStream stream = new PDPageContentStream(pdf, page);
        stream.beginText();
        stream.setFont(PDType1Font.HELVETICA, 12);
        stream.newLineAtOffset(50, 700);
        stream.showText("Nuvo consultation is free");
        stream.endText();
        stream.close();
        pdf.save(pdfOut);
        pdf.close();
        assertTrue(extractor.extract("note.pdf", pdfOut.toByteArray()).contains("Nuvo consultation is free"));

        ByteArrayOutputStream wordOut = new ByteArrayOutputStream();
        XWPFDocument doc = new XWPFDocument();
        XWPFParagraph paragraph = doc.createParagraph();
        paragraph.createRun().setText("Botox from RM200");
        doc.write(wordOut);
        doc.close();
        assertTrue(extractor.extract("prices.docx", wordOut.toByteArray()).contains("Botox from RM200"));
    }

    @Test
    void splitsLongNotesAndKeepsShortOnesWhole() {
        List<String> one = KnowledgeIngestService.split("Opening hours are 10 to 7.");
        assertEquals(1, one.size());

        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 80; i++) {
            longText.append("Line ").append(i).append(" says the trial price is listed and must be checked.\n");
        }
        List<String> parts = KnowledgeIngestService.split(longText.toString());
        assertTrue(parts.size() > 1);
        assertTrue(parts.size() <= KnowledgeIngestService.MAX_PARTS);
    }

    @Test
    void neighboringChunksOverlapSoABoundarySentenceStaysInTheNextChunk() {
        String sentence = "The trial facial costs RM199 and must be booked ahead.";
        StringBuilder text = new StringBuilder();
        while (text.length() < KnowledgeIngestService.PART_CHARS - 20) {
            text.append('a');
        }
        text.append(sentence);
        while (text.length() < KnowledgeIngestService.PART_CHARS + 400) {
            text.append('b');
        }
        List<String> parts = KnowledgeIngestService.split(text.toString());
        assertTrue(parts.size() >= 2);
        assertTrue(parts.get(0).contains(sentence.substring(0, 12)));
        assertTrue(parts.get(1).contains(sentence));
        assertTrue(parts.get(0).length() <= KnowledgeIngestService.PART_CHARS);
    }
}
