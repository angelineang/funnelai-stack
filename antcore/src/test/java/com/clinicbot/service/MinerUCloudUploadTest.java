package com.clinicbot.service;

import com.clinicbot.config.MinerUProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinerUCloudUploadTest {

    @Test
    void signedUploadSendsNoContentTypeAndReturnsMarkdown() throws Exception {
        final boolean[] sawContentType = new boolean[] {false};
        final boolean[] sawFile = new boolean[] {false};
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new com.sun.net.httpserver.HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String path = exchange.getRequestURI().getPath();
                if ("PUT".equals(exchange.getRequestMethod()) && path.endsWith("/upload")) {
                    if (exchange.getRequestHeaders().getFirst("Content-Type") != null) {
                        sawContentType[0] = true;
                        write(exchange, 403, "text/plain", "SignatureDoesNotMatch".getBytes(Charset.forName("UTF-8")));
                        return;
                    }
                    byte[] body = read(exchange.getRequestBody());
                    sawFile[0] = body.length == 4;
                    write(exchange, 200, "text/plain", new byte[0]);
                    return;
                }
                if (path.endsWith("/api/v4/file-urls/batch")) {
                    String upload = "http://127.0.0.1:" + server.getAddress().getPort() + "/mineru.net/upload";
                    String json = "{\"code\":0,\"msg\":\"ok\",\"data\":{\"batch_id\":\"batch-1\",\"file_urls\":[\"" + upload + "\"]}}";
                    write(exchange, 200, "application/json", json.getBytes(Charset.forName("UTF-8")));
                    return;
                }
                if (path.contains("/api/v4/extract-results/batch/")) {
                    String zip = "http://127.0.0.1:" + server.getAddress().getPort() + "/mineru.net/result.zip";
                    String json = "{\"code\":0,\"data\":{\"extract_result\":[{\"state\":\"done\",\"full_zip_url\":\"" + zip + "\"}]}}";
                    write(exchange, 200, "application/json", json.getBytes(Charset.forName("UTF-8")));
                    return;
                }
                if (path.endsWith("/result.zip")) {
                    write(exchange, 200, "application/zip", zipBytes());
                    return;
                }
                write(exchange, 404, "text/plain", new byte[0]);
            }
        });
        server.start();
        try {
            MinerUProperties properties = new MinerUProperties();
            properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/mineru.net");
            properties.setApiToken("test-token");
            MinerUClient client = new MinerUClient(properties);
            String markdown = client.parse("ant core .pdf", new byte[] {1, 2, 3, 4});
            assertEquals("Nuvo Clinic hours are 10 to 7.", markdown);
            assertTrue(sawFile[0]);
            assertTrue(!sawContentType[0]);
        } finally {
            server.stop(0);
        }
    }

    private static byte[] zipBytes() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(bytes);
        zip.putNextEntry(new ZipEntry("full.md"));
        zip.write("Nuvo Clinic hours are 10 to 7.".getBytes(Charset.forName("UTF-8")));
        zip.closeEntry();
        zip.close();
        return bytes.toByteArray();
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void write(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, body.length);
        OutputStream out = exchange.getResponseBody();
        out.write(body);
        out.close();
    }
}
