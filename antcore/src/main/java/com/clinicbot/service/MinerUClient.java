package com.clinicbot.service;

import com.clinicbot.config.MinerUProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.Iterator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Sends an uploaded PDF or office file to MinerU over HTTP and returns markdown.
 * Uses the CPU pipeline backend. FunnelAI itself does not load MinerU models.
 */
@Service
public class MinerUClient {

    private static final Logger log = LoggerFactory.getLogger(MinerUClient.class);
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int POLL_LIMIT = 60;
    private static final long POLL_WAIT_MS = 2000L;

    private final MinerUProperties properties;
    private final RestTemplate http;
    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    public MinerUClient(MinerUProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(180000);
        this.http = new RestTemplate(factory);
    }

    MinerUClient(MinerUProperties properties, RestTemplate http) {
        this.properties = properties;
        this.http = http;
    }

    public boolean enabled() {
        return properties != null && hasText(properties.getBaseUrl());
    }

    public String parse(String filename, byte[] bytes) {
        if (!enabled()) {
            throw new IllegalArgumentException("MinerU is not configured.");
        }
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("That file is empty.");
        }
        String name = filename == null || filename.trim().isEmpty() ? "upload.pdf" : filename.trim();
        try {
            if (cloudApi()) {
                return parseCloud(name, bytes);
            }
            return parseLocalApi(name, bytes);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("MinerU could not read {}", name, ex);
            throw new IllegalArgumentException("That file could not be read by MinerU.");
        }
    }

    boolean cloudApi() {
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().toLowerCase();
        return base.contains("mineru.net");
    }

    private String parseLocalApi(String filename, byte[] bytes) throws Exception {
        final String name = filename;
        ByteArrayResource file = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return name;
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<String, Object>();
        body.add("files", file);
        body.add("backend", "pipeline");
        body.add("return_md", "true");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        applyToken(headers);
        String url = trimSlash(properties.getBaseUrl()) + "/file_parse";
        ResponseEntity<String> response = http.exchange(
                url, HttpMethod.POST, new HttpEntity<MultiValueMap<String, Object>>(body, headers), String.class);
        String markdown = markdownFromParseJson(response.getBody());
        if (!hasText(markdown)) {
            throw new IllegalArgumentException("MinerU returned no text for that file.");
        }
        return markdown;
    }

    private String parseCloud(String filename, byte[] bytes) throws Exception {
        if (!hasText(properties.getApiToken())) {
            throw new IllegalArgumentException("MinerU cloud needs MINERU_API_TOKEN.");
        }
        String created = postJson(trimSlash(properties.getBaseUrl()) + "/api/v4/file-urls/batch",
                "{\"files\":[{\"name\":" + json.writeValueAsString(filename) + "}],\"model_version\":\"pipeline\"}");
        JsonNode root = json.readTree(created);
        if (root.path("code").asInt(-1) != 0) {
            throw new IllegalArgumentException(cloudError(root));
        }
        String batchId = root.path("data").path("batch_id").asText("");
        JsonNode urls = root.path("data").path("file_urls");
        if (!hasText(batchId) || !urls.isArray() || urls.size() == 0) {
            throw new IllegalArgumentException("MinerU did not accept that file.");
        }
        putSignedFile(urls.get(0).asText(), bytes);

        String zipUrl = "";
        for (int i = 0; i < POLL_LIMIT; i++) {
            String statusJson = getJson(trimSlash(properties.getBaseUrl()) + "/api/v4/extract-results/batch/" + batchId);
            JsonNode status = json.readTree(statusJson);
            JsonNode results = status.path("data").path("extract_result");
            JsonNode first = results.isArray() && results.size() > 0 ? results.get(0) : status.path("data");
            String state = first.path("state").asText("");
            if ("failed".equals(state)) {
                throw new IllegalArgumentException(cloudError(first));
            }
            if ("done".equals(state)) {
                zipUrl = first.path("full_zip_url").asText("");
                break;
            }
            Thread.sleep(POLL_WAIT_MS);
        }
        if (!hasText(zipUrl)) {
            throw new IllegalArgumentException("MinerU did not finish reading that file.");
        }
        ResponseEntity<byte[]> zip = http.exchange(zipUrl, HttpMethod.GET, new HttpEntity<Void>(new HttpHeaders()), byte[].class);
        String markdown = markdownFromZip(zip.getBody());
        if (!hasText(markdown)) {
            throw new IllegalArgumentException("MinerU returned no text for that file.");
        }
        return markdown;
    }

    /**
     * Puts the file on the signed MinerU URL. That signature allows no Content-Type header.
     * RestTemplate adds application/octet-stream, and the store then rejects the upload.
     */
    static void putSignedFile(String url, byte[] bytes) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(180000);
        conn.setRequestMethod("PUT");
        conn.setDoOutput(true);
        conn.setInstanceFollowRedirects(false);
        conn.setFixedLengthStreamingMode(bytes.length);
        OutputStream out = conn.getOutputStream();
        try {
            out.write(bytes);
        } finally {
            out.close();
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            InputStream err = conn.getErrorStream();
            if (err != null) {
                err.close();
            }
            conn.disconnect();
            throw new IllegalArgumentException("MinerU did not accept that file.");
        }
        InputStream in = conn.getInputStream();
        if (in != null) {
            in.close();
        }
        conn.disconnect();
    }

    private String postJson(String url, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        applyToken(headers);
        ResponseEntity<String> response = http.exchange(
                url, HttpMethod.POST, new HttpEntity<String>(body, headers), String.class);
        return response.getBody();
    }

    private String getJson(String url) {
        HttpHeaders headers = new HttpHeaders();
        applyToken(headers);
        ResponseEntity<String> response = http.exchange(
                url, HttpMethod.GET, new HttpEntity<Void>(headers), String.class);
        return response.getBody();
    }

    private void applyToken(HttpHeaders headers) {
        if (hasText(properties.getApiToken())) {
            headers.setBearerAuth(properties.getApiToken().trim());
        }
    }

    static String markdownFromParseJson(String body) throws Exception {
        if (body == null || body.trim().isEmpty()) {
            return "";
        }
        JsonNode root = new ObjectMapper().readTree(body);
        String direct = firstText(root, "md_content", "markdown_content", "markdown", "md");
        if (hasText(direct)) {
            return direct;
        }
        JsonNode results = root.get("results");
        if (results != null && results.isObject()) {
            Iterator<JsonNode> values = results.elements();
            while (values.hasNext()) {
                String found = firstText(values.next(), "md_content", "markdown_content", "markdown", "md");
                if (hasText(found)) {
                    return found;
                }
            }
        }
        JsonNode data = root.get("data");
        if (data != null) {
            String found = firstText(data, "md_content", "markdown_content", "markdown", "md");
            if (hasText(found)) {
                return found;
            }
        }
        return "";
    }

    static String markdownFromZip(byte[] zipBytes) throws Exception {
        if (zipBytes == null || zipBytes.length == 0) {
            return "";
        }
        ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes));
        try {
            String fallback = "";
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName() == null ? "" : entry.getName().replace('\\', '/');
                if (entry.isDirectory() || !name.toLowerCase().endsWith(".md")) {
                    continue;
                }
                String text = readFully(zip);
                if (name.toLowerCase().endsWith("full.md")) {
                    return text;
                }
                if (!hasText(fallback)) {
                    fallback = text;
                }
            }
            return fallback;
        } finally {
            zip.close();
        }
    }

    private static String readFully(ZipInputStream zip) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = zip.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), UTF8);
    }

    private static String firstText(JsonNode node, String... keys) {
        if (node == null) {
            return "";
        }
        for (int i = 0; i < keys.length; i++) {
            JsonNode value = node.get(keys[i]);
            if (value != null && value.isTextual() && hasText(value.asText())) {
                return value.asText();
            }
        }
        return "";
    }

    private static String cloudError(JsonNode node) {
        String msg = node.path("msg").asText("");
        if (!hasText(msg)) {
            msg = node.path("err_msg").asText("");
        }
        return hasText(msg) ? msg : "That file could not be read by MinerU.";
    }

    private static String trimSlash(String url) {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
