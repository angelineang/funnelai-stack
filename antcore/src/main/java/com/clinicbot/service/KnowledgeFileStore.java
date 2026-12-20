package com.clinicbot.service;

import com.amazonaws.auth.DefaultAWSCredentialsProviderChain;
import com.amazonaws.client.builder.AwsClientBuilder.EndpointConfiguration;
import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.AmazonS3ClientBuilder;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.S3Object;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Keeps the original uploaded knowledge file. A bucket is used when KNOWLEDGE_S3_BUCKET is set.
 * KNOWLEDGE_S3_ENDPOINT points that bucket at Alibaba OSS. An empty endpoint uses Amazon S3.
 * Otherwise the file is written under KNOWLEDGE_FILE_DIR. The extracted text stays in the knowledge chunks.
 */
@Service
public class KnowledgeFileStore {

    private final String fileDir;
    private final String bucket;
    private final String region;
    private final String endpoint;
    private volatile AmazonS3 s3;

    @Autowired
    public KnowledgeFileStore(@Value("${knowledge.file-dir:data/knowledge-files}") String fileDir,
                              @Value("${knowledge.s3-bucket:}") String bucket,
                              @Value("${knowledge.s3-region:ap-southeast-1}") String region,
                              @Value("${knowledge.s3-endpoint:}") String endpoint) {
        this.fileDir = fileDir == null || fileDir.trim().isEmpty() ? "data/knowledge-files" : fileDir.trim();
        this.bucket = bucket == null ? "" : bucket.trim();
        this.region = region == null || region.trim().isEmpty() ? "ap-southeast-1" : region.trim();
        this.endpoint = endpoint == null ? "" : endpoint.trim();
    }

    KnowledgeFileStore(String fileDir, String bucket, String region) {
        this(fileDir, bucket, region, "");
    }

    public String save(Long tenantId, String documentKey, String filename, byte[] bytes) {
        if (tenantId == null || documentKey == null || documentKey.trim().isEmpty()) {
            throw new IllegalArgumentException("That upload could not be saved.");
        }
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("That file is empty.");
        }
        String key = tenantId + "/" + safe(documentKey) + "/" + safe(filename);
        try {
            if (useS3()) {
                ObjectMetadata meta = new ObjectMetadata();
                meta.setContentLength(bytes.length);
                client().putObject(bucket, key, new java.io.ByteArrayInputStream(bytes), meta);
            } else {
                File target = localFile(key);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IllegalArgumentException("That upload could not be saved.");
                }
                FileOutputStream out = new FileOutputStream(target);
                try {
                    out.write(bytes);
                } finally {
                    out.close();
                }
            }
            return key;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("That upload could not be saved.");
        }
    }

    public byte[] read(String storageKey) {
        String key = checkedKey(storageKey);
        try {
            if (useS3()) {
                S3Object object = client().getObject(bucket, key);
                try {
                    return readAll(object.getObjectContent());
                } finally {
                    object.close();
                }
            }
            File file = localFile(key);
            if (!file.isFile()) {
                throw new IllegalArgumentException("That uploaded file is no longer stored.");
            }
            FileInputStream in = new FileInputStream(file);
            try {
                return readAll(in);
            } finally {
                in.close();
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("That uploaded file could not be opened.");
        }
    }

    public void delete(String storageKey) {
        if (storageKey == null || storageKey.trim().isEmpty()) {
            return;
        }
        String key = checkedKey(storageKey);
        try {
            if (useS3()) {
                client().deleteObject(bucket, key);
                return;
            }
            File file = localFile(key);
            if (file.isFile()) {
                file.delete();
            }
            File parent = file.getParentFile();
            if (parent != null && parent.isDirectory()) {
                String[] left = parent.list();
                if (left != null && left.length == 0) {
                    parent.delete();
                }
            }
        } catch (RuntimeException ex) {
            // The knowledge row can still be removed if the stored file is already gone.
        }
    }

    boolean useS3() {
        return !bucket.isEmpty();
    }

    private AmazonS3 client() {
        AmazonS3 existing = s3;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (s3 == null) {
                AmazonS3ClientBuilder builder = AmazonS3ClientBuilder.standard()
                        .withCredentials(DefaultAWSCredentialsProviderChain.getInstance());
                if (endpoint.isEmpty()) {
                    builder.withRegion(region);
                } else {
                    builder.withEndpointConfiguration(new EndpointConfiguration(endpoint, region))
                            .withPathStyleAccessEnabled(false)
                            .withChunkedEncodingDisabled(true);
                }
                s3 = builder.build();
            }
            return s3;
        }
    }

    private File localFile(String key) {
        return new File(fileDir, key.replace('/', File.separatorChar));
    }

    private static String checkedKey(String storageKey) {
        String key = storageKey == null ? "" : storageKey.trim().replace('\\', '/');
        if (key.isEmpty() || key.contains("..") || key.startsWith("/")) {
            throw new IllegalArgumentException("That uploaded file is no longer stored.");
        }
        return key;
    }

    static String safe(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return "upload.bin";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length() && out.length() < 180; i++) {
            char c = text.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || c < 32) {
                out.append('_');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
