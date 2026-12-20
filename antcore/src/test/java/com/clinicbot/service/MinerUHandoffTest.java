package com.clinicbot.service;

import com.clinicbot.config.MinerUProperties;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MinerUHandoffTest {

    @Test
    void uploadedPdfUsesMinerUTextAndDoesNotNeedALiveService() {
        MinerUClient minerU = mock(MinerUClient.class);
        when(minerU.enabled()).thenReturn(true);
        when(minerU.parse(eq("menu.pdf"), any(byte[].class))).thenReturn("Set lunch RM18");

        DocumentTextExtractor extractor = new DocumentTextExtractor(null, minerU);
        String text = extractor.extract("menu.pdf", new byte[] {1, 2, 3, 4});

        assertEquals("Set lunch RM18", text);
        verify(minerU).parse(eq("menu.pdf"), any(byte[].class));
    }

    @Test
    void uploadedWordFileUsesMinerUText() {
        MinerUClient minerU = mock(MinerUClient.class);
        when(minerU.enabled()).thenReturn(true);
        when(minerU.parse(eq("prices.docx"), any(byte[].class))).thenReturn("Botox from RM200");

        DocumentTextExtractor extractor = new DocumentTextExtractor(null, minerU);
        assertEquals("Botox from RM200", extractor.extract("prices.docx", new byte[] {9, 8, 7}));
        verify(minerU).parse(eq("prices.docx"), any(byte[].class));
    }

    @Test
    void plainTextDoesNotCallMinerU() {
        MinerUClient minerU = mock(MinerUClient.class);
        when(minerU.enabled()).thenReturn(true);

        DocumentTextExtractor extractor = new DocumentTextExtractor(null, minerU);
        String text = extractor.extract("hours.txt", "Open 10 to 7.".getBytes(Charset.forName("UTF-8")));

        assertEquals("Open 10 to 7.", text);
        verify(minerU, never()).parse(any(String.class), any(byte[].class));
    }

    @Test
    void parseJsonHandsMarkdownToTheCaller() throws Exception {
        String body = "{\"results\":{\"menu.pdf\":{\"md_content\":\"Set lunch RM18\"}}}";
        assertEquals("Set lunch RM18", MinerUClient.markdownFromParseJson(body));
    }

    @Test
    void zipHandsFullMarkdownToTheCaller() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(bytes);
        zip.putNextEntry(new ZipEntry("menu/full.md"));
        zip.write("Weekend set RM28".getBytes(Charset.forName("UTF-8")));
        zip.closeEntry();
        zip.close();
        assertEquals("Weekend set RM28", MinerUClient.markdownFromZip(bytes.toByteArray()));
    }

    @Test
    void minerUStaysOffUntilTheBaseUrlIsSet() {
        MinerUProperties properties = new MinerUProperties();
        MinerUClient client = new MinerUClient(properties);
        assertFalse(client.enabled());
        properties.setBaseUrl("http://mineru:8000");
        assertTrue(client.enabled());
        assertFalse(client.cloudApi());
        properties.setBaseUrl("https://mineru.net");
        assertTrue(client.cloudApi());
    }
}
