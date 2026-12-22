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
    private static final String WORKER = "worker-1";
    private static final int MAX_ATTEMPTS = 3;

    private final StringRedisTemplate redis;
    private final WhatsAppInboundService whatsAppInboundService;
    private final FacebookMessengerInboundService facebookMessengerInboundService;
    private final FacebookLeadSyncService facebookLeadSyncService;
    private final InstagramSyncService instagramSyncService;
    private final Consumer consumer = Consumer.from(GROUP, WORKER);
    private volatile boolean running;
    private volatile boolean groupReady;
    private Thread worker;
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
            return true;
        } catch (RuntimeException ex) {
            log.warn("Redis inbound queue is unavailable: {}", ex.getMessage());
            return false;
        }
    }

    public void handleNow(String payload) {
        dispatch(payload);
    }

    @javax.annotation.PostConstruct
    public void start() {
        running = true;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "meta-inbound");
        worker.setDaemon(true);
        worker.start();
    }

    @PreDestroy
    public void stop() {
        running = false;
        if (worker != null) {
            worker.interrupt();
        }
    }

    private void loop() {
        while (running) {
            try {
                ensureGroup();
                if (!drain(ReadOffset.from("0"), false)) {
                    drain(ReadOffset.lastConsumed(), true);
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
    private boolean drain(ReadOffset offset, boolean block) {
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
        String attemptsKey = "meta:inbound:attempts:" + recordId;
        List<String> held = Collections.emptyList();
        try {
            Claim claim = claim(payload);
            held = claim.held;
            if (claim.process) {
                dispatch(payload);
            }
            redis.delete(attemptsKey);
            streams().acknowledge(STREAM, GROUP, record.getId());
        } catch (RuntimeException ex) {
            release(held);
            Long attempts = redis.opsForValue().increment(attemptsKey);
            redis.expire(attemptsKey, Duration.ofDays(1));
            log.error("Inbound message {} failed on attempt {}", recordId, attempts, ex);
            if (attempts != null && attempts.longValue() >= MAX_ATTEMPTS) {
                streams().acknowledge(STREAM, GROUP, record.getId());
                log.error("Dropped inbound message {} after {} attempts", recordId, attempts);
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
