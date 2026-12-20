package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * File uploads are visible as EXTRACTING while the file is read, then FAILED with the
 * server error, or stored chunks with no status. Each step commits on its own so a
 * refresh during the upload sees the real row.
 */
@Service
public class KnowledgeUploadService {

    static final int TITLE_CHARS = 220;
    static final int NAME_CHARS = 255;
    static final int ERROR_CHARS = 2000;

    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private final KnowledgeIngestService knowledgeIngestService;
    private final KnowledgeFileStore knowledgeFileStore;

    public KnowledgeUploadService(KnowledgeDocumentRepository knowledgeDocumentRepository,
                                  KnowledgeIngestService knowledgeIngestService,
                                  KnowledgeFileStore knowledgeFileStore) {
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
        this.knowledgeIngestService = knowledgeIngestService;
        this.knowledgeFileStore = knowledgeFileStore;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public KnowledgeDocument begin(Tenant tenant, String title, String filename, long fileSize) {
        String cleanFile = clip(filename == null || filename.trim().isEmpty() ? "upload.txt" : filename, NAME_CHARS);
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            cleanTitle = cleanFile;
        }
        cleanTitle = clip(cleanTitle, TITLE_CHARS);
        KnowledgeDocument doc = new KnowledgeDocument();
        doc.setTenantId(tenant.getId());
        doc.setDocumentKey(UUID.randomUUID().toString());
        doc.setTitle(cleanTitle);
        doc.setSource(cleanFile);
        doc.setFileName(cleanFile);
        if (fileSize > 0L) {
            doc.setFileSize(Long.valueOf(fileSize));
        }
        doc.setStatus(KnowledgeDocument.EXTRACTING);
        doc.setCreatedAt(Instant.now());
        return knowledgeDocumentRepository.save(doc);
    }

    /** Keeps the original bytes before the file is read. A failed read still leaves the file on record. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void rememberFile(KnowledgeDocument pending, String filename, byte[] bytes) {
        if (pending == null || pending.getId() == null) {
            return;
        }
        String key = knowledgeFileStore.save(pending.getTenantId(), pending.getDocumentKey(), filename, bytes);
        KnowledgeDocument doc = knowledgeDocumentRepository.findById(pending.getId()).orElse(null);
        if (doc == null) {
            knowledgeFileStore.delete(key);
            throw new IllegalArgumentException("That upload could not be saved.");
        }
        doc.setStorageKey(key);
        if (bytes != null && bytes.length > 0 && (doc.getFileSize() == null || doc.getFileSize().longValue() <= 0L)) {
            doc.setFileSize(Long.valueOf(bytes.length));
        }
        knowledgeDocumentRepository.save(doc);
        pending.setStorageKey(key);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void rememberSize(KnowledgeDocument pending, int byteLength) {
        if (pending == null || pending.getId() == null || byteLength <= 0) {
            return;
        }
        KnowledgeDocument doc = knowledgeDocumentRepository.findById(pending.getId()).orElse(null);
        if (doc == null || (doc.getFileSize() != null && doc.getFileSize().longValue() > 0L)) {
            return;
        }
        doc.setFileSize(Long.valueOf(byteLength));
        knowledgeDocumentRepository.save(doc);
    }

    @Transactional
    public int complete(Tenant tenant, KnowledgeDocument pending, String title, String content, String filename) {
        String key = pending.getDocumentKey();
        int chunks = knowledgeIngestService.ingestText(tenant, title, content, filename, key);
        KnowledgeDocument doc = knowledgeDocumentRepository.findById(pending.getId()).orElse(null);
        if (doc == null) {
            throw new IllegalArgumentException("That upload could not be saved.");
        }
        doc.setStatus(null);
        doc.setError(null);
        knowledgeDocumentRepository.save(doc);
        return chunks;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(KnowledgeDocument pending, String message) {
        if (pending == null || pending.getId() == null) {
            return;
        }
        KnowledgeDocument doc = knowledgeDocumentRepository.findById(pending.getId()).orElse(null);
        if (doc == null) {
            return;
        }
        doc.setStatus(KnowledgeDocument.FAILED);
        doc.setError(failureMessage(message));
        knowledgeDocumentRepository.save(doc);
    }

    public static String failureMessage(String message) {
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            return "That file could not be read. Use a text PDF, Word file, or a clear photo.";
        }
        return clip(text, ERROR_CHARS);
    }

    private static String clip(String value, int max) {
        String text = value == null ? "" : value.trim();
        if (text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }
}
