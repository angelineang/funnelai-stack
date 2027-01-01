package com.clinicbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds Meta webhook bodies so a burst does not keep the callback busy while the bot replies.
 * One worker reads the stream. Redis keeps the waiting messages if this process restarts.
 */
@Component
public class InboundQueue {

    private static final Logger log = LoggerFactory.getLogger(InboundQueue.class);

    static final String STREAM = "meta:inbound";
    private static final String GROUP = "antcore";
    private static final int WORKERS = 3;
    private static final int MAX_ATTEMPTS = 5;
    private static final String RETRY_SET = "meta:inbound:retry";
    /** Backoff seconds before attempt 2..5; transient Meta/DB/LLM failures
     *  used to burn all 3 attempts in milliseconds and drop the message. */
    static long backoffSeconds(int attempt) {
        long[] steps = {5L, 15L, 45L, 120L};
        int i = Math.min(Math.max(attempt - 1, 0), steps.length - 1);
        return steps[i];
    }

    private final StringRedisTemplate redis;
    private final WhatsAppInboundService whatsAppInboundService;
    private final FacebookMessengerInboundService facebookMessengerInboundService;
    private final FacebookLeadSyncService facebookLeadSyncService;
    private final InstagramSyncService instagramSyncService;
    private volatile boolean running;
    private volatile boolean groupReady;
    private final java.util.List<Thread> workers = new ArrayList<Thread>();
    private long lastOutageLog;

    public InboundQueue(StringRedisTemplate redis,
                        WhatsAppInboundService whatsAppInboundService,
                        FacebookMessengerInboundService facebookMessengerInboundService,
                        FacebookLeadSyncService facebookLeadSyncService,
                        InstagramSyncService instagramSyncService) {
        this.redis = redis;
        this.whatsAppInboundService = whatsAppInboundService;
        this.facebookMessengerInboundService = facebookMessengerInboundService;
        this.facebookLeadSyncService = facebookLeadSyncService;
        this.instagramSyncService = instagramSyncService;
    }

    /** Puts the raw webhook on the stream. False means Redis did not take it. */
    public boolean offer(String payload) {
        if (payload == null || payload.trim().isEmpty()) {
            return true;
        }
        try {
            streams().add(StreamRecords.string(Collections.singletonMap("payload", payload)).withStreamKey(STREAM));
            redis.opsForValue().set("meta:inbound:lastReceivedAt", String.valueOf(System.currentTimeMillis()));
            // Acked records otherwise grow the stream forever.
            try { streams().trim(STREAM, 10000L, true); } catch (RuntimeException ignored) { }
            return true;
        } catch (RuntimeException ex) {
            log.warn("Redis inbound queue is unavailable: {}", ex.getMessage());
            return false;
        }
    }

    /**
     * Aggregate queue proof for Support reliability: counts/times only,
     * never payloads or customer data. Nulls when Redis cannot answer —
     * honest "not recorded", never invented zeroes for a dead queue.
     */
    public java.util.Map<String, Object> stats() {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<String, Object>();
        try {
            Long waiting = streams().size(STREAM);
            out.put("waiting", waiting);
            out.put("retryWaiting", redis.opsForZSet().zCard(RETRY_SET));
            out.put("lastReceivedAt", epochText(redis.opsForValue().get("meta:inbound:lastReceivedAt")));
            out.put("lastProcessedAt", epochText(redis.opsForValue().get("meta:inbound:lastProcessedAt")));
            String dropped = redis.opsForValue().get("meta:inbound:dropped");
            out.put("dropped", dropped == null ? Long.valueOf(0L) : Long.valueOf(Long.parseLong(dropped)));
            out.put("available", Boolean.TRUE);
        } catch (RuntimeException ex) {
            out.put("available", Boolean.FALSE);
        }
        return out;
    }

    private static String epochText(String millis) {
        if (millis == null || millis.trim().isEmpty()) return null;
        try {
            return java.time.Instant.ofEpochMilli(Long.parseLong(millis.trim())).toString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public void handleNow(String payload) {
        // Redis-down fallback used to bypass the dedupe claim entirely, so a
        // Meta retry could answer the same message twice.
        Claim claim = claim(payload);
        try {
            if (claim.process) {
                dispatch(payload);
            }
        } catch (RuntimeException ex) {
            release(claim.held);
            throw ex;
        }
    }

    @javax.annotation.PostConstruct
    public void start() {
        running = true;
        // One serial worker meant one slow LLM reply delayed every later
        // inbound ("sometimes reaches, sometimes not"). Three consumers;
        // dedupe claim is atomic in Redis, mid check in DB is idempotent.
        for (int i = 1; i <= WORKERS; i++) {
            final Consumer consumer = Consumer.from(GROUP, "worker-" + i);
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    loop(consumer);
                }
            }, "meta-inbound-" + i);
            t.setDaemon(true);
            t.start();
            workers.add(t);
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        for (Thread t : workers) {
            t.interrupt();
        }
    }

    private void loop(Consumer consumer) {
        while (running) {
            try {
                ensureGroup();
                promoteDueRetries();
                if (!drain(consumer, ReadOffset.from("0"), false)) {
                    drain(consumer, ReadOffset.lastConsumed(), true);
                }
            } catch (RuntimeException ex) {
                if (!running) {
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastOutageLog > 30000L) {
                    log.warn("Inbound worker is waiting for Redis: {}", ex.getMessage());
                    lastOutageLog = now;
                }
                sleep(Duration.ofSeconds(2));
            }
        }
    }

    /** True when at least one record was taken, so a pending backlog is finished before waiting. */
    private boolean drain(Consumer consumer, ReadOffset offset, boolean block) {
        StreamReadOptions options = StreamReadOptions.empty().count(20);
        if (block) {
            options = options.block(Duration.ofSeconds(2));
        }
        List<MapRecord<String, String, String>> records = streams().read(
                consumer, options, StreamOffset.create(STREAM, offset));
        if (records == null || records.isEmpty()) {
            return false;
        }
        for (int i = 0; i < records.size(); i++) {
            take(records.get(i));
        }
        return true;
    }

    private void take(MapRecord<String, String, String> record) {
        String recordId = record.getId() == null ? "" : record.getId().getValue();
        String payload = record.getValue() == null ? null : record.getValue().get("payload");
        int attempt = parseAttempt(record.getValue() == null ? null : record.getValue().get("attempt"));
        List<String> held = Collections.emptyList();
        try {
            Claim claim = claim(payload);
            held = claim.held;
            if (claim.process) {
                dispatch(payload);
            }
            streams().acknowledge(STREAM, GROUP, record.getId());
            redis.opsForValue().set("meta:inbound:lastProcessedAt", String.valueOf(System.currentTimeMillis()));
        } catch (RuntimeException ex) {
            release(held);
            log.error("Inbound message {} failed on attempt {}", recordId, attempt, ex);
            streams().acknowledge(STREAM, GROUP, record.getId());
            if (attempt >= MAX_ATTEMPTS) {
                redis.opsForValue().increment("meta:inbound:dropped");
                redis.opsForValue().set("meta:inbound:lastError",
                        ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage()));
                log.error("Dropped inbound message {} after {} attempts", recordId, attempt);
            } else if (payload != null) {
                // Delayed retry via sorted set; other messages keep flowing.
                long due = System.currentTimeMillis() + backoffSeconds(attempt) * 1000L;
                redis.opsForZSet().add(RETRY_SET, (attempt + 1) + "\n" + payload, due);
            }
        }
    }

    /** A repeat of the same Meta ids is skipped. Keys we just wrote are released if the reply fails. */
    private Claim claim(String payload) {
        if (payload == null || payload.trim().isEmpty()) {
            return new Claim(false, Collections.<String>emptyList());
        }
        List<String> ids = InboundMessageIds.fromPayload(payload);
        if (ids.isEmpty()) {
            return new Claim(true, Collections.<String>emptyList());
        }
        List<String> held = new ArrayList<String>();
        for (int i = 0; i < ids.size(); i++) {
            Boolean added = redis.opsForValue().setIfAbsent(seenKey(ids.get(i)), "1", Duration.ofHours(24));
            if (Boolean.TRUE.equals(added)) {
                held.add(ids.get(i));
            }
        }
        return new Claim(!held.isEmpty(), held);
    }

    private void release(List<String> ids) {
        for (int i = 0; i < ids.size(); i++) {
            redis.delete(seenKey(ids.get(i)));
        }
    }

    private static final class Claim {
        private final boolean process;
        private final List<String> held;

        private Claim(boolean process, List<String> held) {
            this.process = process;
            this.held = held;
        }
    }

    private static String seenKey(String id) {
        return "meta:seen:" + id;
    }

    private static int parseAttempt(String value) {
        try {
            return value == null ? 1 : Math.max(1, Integer.parseInt(value.trim()));
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    /** Move due delayed retries back onto the stream (one worker wins each). */
    private void promoteDueRetries() {
        java.util.Set<String> due = redis.opsForZSet()
                .rangeByScore(RETRY_SET, 0, System.currentTimeMillis(), 0, 20);
        if (due == null) {
            return;
        }
        for (String item : due) {
            Long removed = redis.opsForZSet().remove(RETRY_SET, item);
            if (removed == null || removed.longValue() == 0L) {
                continue;
            }
            int nl = item.indexOf('\n');
            String attempt = nl > 0 ? item.substring(0, nl) : "2";
            String payload = nl > 0 ? item.substring(nl + 1) : item;
            java.util.Map<String, String> fields = new java.util.HashMap<String, String>();
            fields.put("payload", payload);
            fields.put("attempt", attempt);
            streams().add(StreamRecords.string(fields).withStreamKey(STREAM));
        }
    }

    private void dispatch(String payload) {
        if (InstagramSyncService.isInstagram(payload)) {
            instagramSyncService.handleWebhookPayload(payload);
        } else if (FacebookLeadSyncService.isLeadgen(payload)) {
            facebookLeadSyncService.handleLeadgenWebhook(payload);
        } else if (FacebookMessengerPayload.isMessenger(payload)) {
            facebookMessengerInboundService.handleWebhookPayload(payload);
        } else {
            whatsAppInboundService.handleWebhookPayload(payload);
        }
    }

    private void ensureGroup() {
        if (groupReady) {
            return;
        }
        try {
            streams().createGroup(STREAM, ReadOffset.from("0"), GROUP);
        } catch (RuntimeException ex) {
            if (!busyGroup(ex)) {
                throw ex;
            }
        }
        groupReady = true;
    }

    private static boolean busyGroup(Throwable ex) {
        while (ex != null) {
            String message = ex.getMessage();
            if (message != null && message.contains("BUSYGROUP")) {
                return true;
            }
            ex = ex.getCause();
        }
        return false;
    }

    private StreamOperations<String, String, String> streams() {
        return redis.opsForStream();
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
