package com.clinicbot.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeFileStoreTest {

    @TempDir
    Path dir;

    @Test
    void saveReadAndDeleteKeepTheOriginalBytes() {
        KnowledgeFileStore store = new KnowledgeFileStore(dir.toString(), "", "ap-southeast-1");
        byte[] bytes = "price list".getBytes(StandardCharsets.UTF_8);
        String key = store.save(Long.valueOf(7L), "doc-1", "menu.pdf", bytes);
        assertEquals("7/doc-1/menu.pdf", key);
        assertArrayEquals(bytes, store.read(key));
        store.delete(key);
        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class, () -> store.read(key));
        assertTrue(missing.getMessage().contains("no longer stored"));
    }

    @Test
    void pathEscapeIsRejected() {
        KnowledgeFileStore store = new KnowledgeFileStore(dir.toString(), "", "ap-southeast-1");
        assertThrows(IllegalArgumentException.class, () -> store.read("../secret.txt"));
        assertEquals("upload.bin", KnowledgeFileStore.safe(""));
        assertEquals("a_b.pdf", KnowledgeFileStore.safe("a/b.pdf"));
    }

    @Test
    void bucketTurnsObjectStorageOn() {
        KnowledgeFileStore disk = new KnowledgeFileStore(dir.toString(), "", "ap-southeast-1", "");
        KnowledgeFileStore oss = new KnowledgeFileStore(dir.toString(), "antcore-knowledge-files", "ap-southeast-1",
                "https://s3.oss-ap-southeast-1-internal.aliyuncs.com");
        assertFalse(disk.useS3());
        assertTrue(oss.useS3());
    }

    @Test
    void springCanCreateKnowledgeFileStore() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(PropertySourcesPlaceholderConfigurer.class, KnowledgeFileStore.class);
        context.refresh();
        try {
            KnowledgeFileStore store = context.getBean(KnowledgeFileStore.class);
            assertNotNull(store);
            assertFalse(store.useS3());
        } finally {
            context.close();
        }
    }
}
