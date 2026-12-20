package com.clinicbot.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;

/**
 * Reads an uploaded knowledge file into plain text. The original file is kept separately by KnowledgeFileStore.
 * PDF and office files go through MinerU when {@code MINERU_BASE_URL} is set.
 */
@Service
public class DocumentTextExtractor {

    private final OpenAiClientService openAiClientService;
    private final MinerUClient minerUClient;

    public DocumentTextExtractor(OpenAiClientService openAiClientService, MinerUClient minerUClient) {
        this.openAiClientService = openAiClientService;
        this.minerUClient = minerUClient;
    }

    public String extract(String filename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("That file is empty.");
        }
        String name = filename == null ? "" : filename.toLowerCase();
        try {
            if (name.endsWith(".txt")) {
                return new String(bytes, "UTF-8");
            }
            if (minerUClient != null && minerUClient.enabled() && minerUFile(name)) {
                return minerUClient.parse(filename, bytes);
            }
            if (name.endsWith(".pdf")) {
                PDDocument document = PDDocument.load(bytes);
                try {
                    return new PDFTextStripper().getText(document);
                } finally {
                    document.close();
                }
            }
            if (name.endsWith(".docx")) {
                XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes));
                try {
                    XWPFWordExtractor extractor = new XWPFWordExtractor(document);
                    try {
                        return extractor.getText();
                    } finally {
                        extractor.close();
                    }
                } finally {
                    document.close();
                }
            }
            if (name.endsWith(".doc")) {
                HWPFDocument document = new HWPFDocument(new ByteArrayInputStream(bytes));
                try {
                    WordExtractor extractor = new WordExtractor(document);
                    try {
                        return extractor.getText();
                    } finally {
                        extractor.close();
                    }
                } finally {
                    document.close();
                }
            }
            if (name.endsWith(".png")) {
                return openAiClientService.readImage(bytes, "image/png");
            }
            if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
                return openAiClientService.readImage(bytes, "image/jpeg");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("That file could not be read. Use a text PDF, Word file, or a clear photo.");
        }
        throw new IllegalArgumentException("Use a PDF, Word, JPG, PNG, or TXT file.");
    }

    static boolean minerUFile(String lowerName) {
        return lowerName.endsWith(".pdf")
                || lowerName.endsWith(".doc")
                || lowerName.endsWith(".docx")
                || lowerName.endsWith(".ppt")
                || lowerName.endsWith(".pptx")
                || lowerName.endsWith(".xls")
                || lowerName.endsWith(".xlsx");
    }
}
