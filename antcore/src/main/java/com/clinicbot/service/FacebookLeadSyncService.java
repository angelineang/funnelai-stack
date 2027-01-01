package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Imports Facebook Page leads into CRM under the core permissions already
 * requested (pages_messaging / pages_read_engagement / pages_read_user_content):
 * existing Messenger conversations and Page post comments become tenant-scoped
 * Lead rows (channel=facebook, deduped by tenant+PSID/author id), and imported
 * messages land in chat_log deduped by external message id so they show in the
 * Chatbot inbox and CRM thread.
 *
 * Lead Ads form submissions: testing works before Advanced Access under
 * Standard Access when the connecting profile has an app role / Page admin
 * task, the token actually carries leads_retrieval (+ pages_manage_ads),
 * and Lead Access is assigned to this app for the Page. Advanced Access
 * (separate ads submission) is only needed for customer Pages whose admins
 * have no app role. Until the test setup is complete Graph rejects the
 * fetch and we report leadAdsAccess=gated with the exact test steps
 * instead of faking data.
 */
@Service
public class FacebookLeadSyncService {

    private static final Logger log = LoggerFactory.getLogger(FacebookLeadSyncService.class);
    private static final String GRAPH = "https://graph.facebook.com/v21.0";
    public static final String LEAD_ADS_GATED_MESSAGE =
            "Lead Ads test setup incomplete. Test leads CAN sync before Advanced Access: "
                    + "1) reconnect Facebook and grant leads_retrieval, "
                    + "2) Business Settings > Integrations > Lead Access: assign the antcoreAI app to this Page, "
                    + "3) create a test lead in Meta's Lead Ads Testing Tool, "
                    + "4) Sync Facebook leads again. "
                    + "Advanced Access (ads submission) is only needed for customer Pages.";
    public static final String LEAD_ADS_GRANTED_MESSAGE =
            "Lead Ads access works (test/Standard Access or Advanced Access): form leads sync into CRM.";

    private final CompanyChannelRepository channels;
    private final LeadRepository leads;
    private final ChatLogRepository chatLogs;
    private final SocialCommentRepository comments;
    private final TenantRepository tenants;
    private final SocialCommentService socialCommentService;
    private final FacebookMessengerService messenger;
    private final AppProperties appProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();
    // Bounded first sync: recent conversations/messages/comments/forms only.
    static final int MAX_CONVERSATIONS = 50;
    static final int MAX_MESSAGES_PER_CONVERSATION = 10;
    static final int MAX_COMMENT_LEADS = 200;
    static final int MAX_LEADGEN_FORMS = 10;
    static final int MAX_LEADS_PER_FORM = 50;
    /** One running sync per tenant; job state for status polling. */
    private final ConcurrentHashMap<Long, Map<String, Object>> jobs =
            new ConcurrentHashMap<Long, Map<String, Object>>();
    private final ConcurrentHashMap<Long, AtomicBoolean> running =
            new ConcurrentHashMap<Long, AtomicBoolean>();
    /** Last 1-min conversation fallback result per tenant, for portal status. */
    private final ConcurrentHashMap<Long, Map<String, Object>> lastConversationSync =
            new ConcurrentHashMap<Long, Map<String, Object>>();

    public FacebookLeadSyncService(CompanyChannelRepository channels,
                                   LeadRepository leads,
                                   ChatLogRepository chatLogs,
                                   SocialCommentRepository comments,
                                   TenantRepository tenants,
                                   SocialCommentService socialCommentService,
                                   FacebookMessengerService messenger,
                                   AppProperties appProperties,
                                   RestTemplate restTemplate) {
        this.channels = channels;
        this.leads = leads;
        this.chatLogs = chatLogs;
        this.comments = comments;
        this.tenants = tenants;
        this.socialCommentService = socialCommentService;
        this.messenger = messenger;
        this.appProperties = appProperties;
        this.restTemplate = graphTemplate(restTemplate);
    }

    /**
     * Graph calls get short timeouts (5s connect / 15s read), not the shared
     * 60s read timeout: a slow Graph response must never hold a request or a
     * DB connection long enough to 504 the dashboard behind nginx (60s).
     */
    static RestTemplate graphTemplate(RestTemplate base) {
        org.springframework.http.client.SimpleClientHttpRequestFactory factory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        RestTemplate graph = new RestTemplate(factory);
        if (base != null && base.getInterceptors() != null) {
            graph.setInterceptors(new ArrayList<org.springframework.http.client.ClientHttpRequestInterceptor>(
                    base.getInterceptors()));
        }
        return graph;
    }

    /** Counts + gating state for dashboard / CRM. Never includes tokens. */
    public Map<String, Object> statusFor(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean connected = tenant != null && tenant.getId() != null
                && messenger.channelFor(tenant) != null
                && FacebookMessengerService.pageId(messenger.channelFor(tenant)) != null
                && FacebookMessengerService.sendToken(messenger.channelFor(tenant)) != null;
        out.put("facebookConnected", Boolean.valueOf(connected));
        out.put("facebookLeadCount", Long.valueOf(tenant == null || tenant.getId() == null
                ? 0L : leads.countByTenantIdAndChannel(tenant.getId(), "facebook")));
        if (tenant != null && tenant.getId() != null) {
            Map<String, Object> last = lastConversationSync.get(tenant.getId());
            if (last != null) {
                out.put("messengerLastSyncAt", last.get("at"));
                out.put("messengerLastSyncImported", last.get("imported"));
                out.put("messengerLastSyncError", last.get("error"));
            }
            out.put("messengerSyncFallbackSeconds", Integer.valueOf(60));
        }
        long leadAdsLeadCount = tenant == null || tenant.getId() == null
                ? 0L : leads.countByTenantIdAndWaUserStartingWith(tenant.getId(), "fb-lead:");
        out.put("leadAdsLeadCount", Long.valueOf(leadAdsLeadCount));
        String access = connected ? "gated" : "not_connected";
        if (tenant != null && tenant.getId() != null) {
            Map<String, Object> job = jobs.get(tenant.getId());
            if (job != null) {
                out.put("syncJob", new LinkedHashMap<String, Object>(job));
                Object last = job.get("leadAdsAccess");
                if (last != null) {
                    access = String.valueOf(last);
                }
            }
        }
        // Durable proof Lead Ads works: form leads already stored. The
        // in-memory job state is lost on restart, so never fall back to
        // "gated" (and its test instructions) once leads exist.
        if (connected && leadAdsLeadCount > 0) {
            access = "granted";
        }
        out.put("leadAdsAccess", access);
        out.put("leadAdsMessage", "granted".equals(access)
                ? LEAD_ADS_GRANTED_MESSAGE : LEAD_ADS_GATED_MESSAGE);
        return out;
    }

    /**
     * Manual sync: Messenger conversations + comments (via existing comment
     * sync) -> leads. Lead Ads forms are attempted and reported gated when
     * Graph rejects for missing leads_retrieval.
     */
    /**
     * Start sync in the background and return immediately with job state.
     * The HTTP request never waits on Graph; the portal polls
     * GET facebook-leads for syncJob status. One run per tenant at a time.
     */
    public Map<String, Object> startSync(final Tenant tenant) {
        requireChannel(tenant);
        final Long tenantId = tenant.getId();
        AtomicBoolean flag = running.computeIfAbsent(tenantId, k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            Map<String, Object> out = statusFor(tenant);
            out.put("syncStarted", Boolean.FALSE);
            out.put("message", "Facebook lead sync is already running in the background.");
            return out;
        }
        final Map<String, Object> job = new ConcurrentHashMap<String, Object>();
        job.put("status", "running");
        job.put("startedAt", Instant.now().toString());
        jobs.put(tenantId, job);
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                long started = System.currentTimeMillis();
                try {
                    Tenant fresh = tenants.findById(tenantId).orElse(tenant);
                    Map<String, Object> result = sync(fresh);
                    // ConcurrentHashMap rejects null values; sync result
                    // legitimately contains nulls (e.g. no subscription note).
                    putAllNonNull(job, result);
                    job.put("status", "done");
                } catch (RuntimeException ex) {
                    job.put("status", "failed");
                    job.put("error", safeMsg(ex));
                    log.warn("Facebook lead sync failed tenant {} after {}ms: {}",
                            tenantId, System.currentTimeMillis() - started, safeMsg(ex));
                } finally {
                    job.put("finishedAt", Instant.now().toString());
                    job.put("durationMs", Long.valueOf(System.currentTimeMillis() - started));
                    flag.set(false);
                }
            }
        }, "fb-lead-sync-" + tenantId);
        t.setDaemon(true);
        t.start();
        Map<String, Object> out = statusFor(tenant);
        out.put("syncStarted", Boolean.TRUE);
        out.put("syncJob", new LinkedHashMap<String, Object>(job));
        return out;
    }

    /**
     * Synchronous sync body. Deliberately NOT @Transactional: Graph calls
     * (up to 15s each) must not hold a DB connection / row locks, which
     * starved the dashboard into nginx 504s. Each repository save commits
     * on its own; dedupe keys make re-runs idempotent. Phases are isolated
     * so one slow/failing phase still returns partial progress counts.
     */
    public Map<String, Object> sync(Tenant tenant) {
        long started = System.currentTimeMillis();
        CompanyChannel row = requireChannel(tenant);
        String pageId = FacebookMessengerService.pageId(row);
        String token = FacebookMessengerService.sendToken(row);
        java.util.List<String> errors = new ArrayList<String>();
        // Self-heal webhook subscription: if subscribed_fields were overwritten
        // or never applied, Messenger inbound stops while sync still works.
        String subscription = messenger.ensurePageSubscription(row);
        if (subscription != null && subscription.startsWith("failed")) {
            errors.add("messenger subscription: " + subscription);
        }
        int[] conv = new int[]{0, 0};
        long phase = System.currentTimeMillis();
        try {
            conv = syncConversations(tenant, pageId, token);
        } catch (RuntimeException ex) {
            errors.add("conversations: " + safeMsg(ex));
            log.warn("Facebook conversation sync failed for {}: {}", tenant.getCode(), safeMsg(ex));
        }
        log.info("fb-lead-sync tenant={} phase=conversations count={} messages={} ms={}",
                tenant.getCode(), conv[0], conv[1], System.currentTimeMillis() - phase);
        phase = System.currentTimeMillis();
        try {
            socialCommentService.syncComments(tenant);
        } catch (RuntimeException ex) {
            errors.add("comments: " + safeMsg(ex));
            log.warn("Facebook comment sync during lead sync failed for {}: {}",
                    tenant.getCode(), safeMsg(ex));
        }
        int commentLeads = leadsFromComments(tenant, pageId);
        log.info("fb-lead-sync tenant={} phase=comments newLeads={} ms={}",
                tenant.getCode(), commentLeads, System.currentTimeMillis() - phase);
        phase = System.currentTimeMillis();
        Map<String, Object> leadAds = syncLeadAdsForms(tenant, pageId, token);
        log.info("fb-lead-sync tenant={} phase=leadAds access={} ms={} totalMs={}",
                tenant.getCode(), leadAds.get("leadAdsAccess"),
                System.currentTimeMillis() - phase, System.currentTimeMillis() - started);
        // Durable last-sync stamp for the Dashboard Facebook card (the
        // in-memory job dies on restart). Instagram already stamps its row.
        try {
            row.setSyncedAt(java.time.Instant.now());
            channels.save(row);
        } catch (RuntimeException ex) {
            log.warn("Facebook sync stamp not saved tenant {}: {}",
                    tenant.getCode(), safeMsg(ex));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("synced", Integer.valueOf(conv[0] + commentLeads));
        out.put("conversations", Integer.valueOf(conv[0]));
        out.put("messagesImported", Integer.valueOf(conv[1]));
        out.put("commentLeads", Integer.valueOf(commentLeads));
        out.put("durationMs", Long.valueOf(System.currentTimeMillis() - started));
        out.put("messengerSubscription", subscription);
        if (!errors.isEmpty()) {
            out.put("partial", Boolean.TRUE);
            out.put("errors", errors);
        }
        out.putAll(statusFor(tenant));
        out.putAll(leadAds);
        out.put("message", "granted".equals(String.valueOf(leadAds.get("leadAdsAccess")))
                ? LEAD_ADS_GRANTED_MESSAGE : LEAD_ADS_GATED_MESSAGE);
        return out;
    }

    /** Fire-and-forget after Facebook Connect so existing conversations appear without a click. */
    public void syncAsync(Long tenantId) {
        if (tenantId == null) {
            return;
        }
        Tenant tenant = tenants.findById(tenantId).orElse(null);
        if (tenant != null) {
            try {
                startSync(tenant);
            } catch (RuntimeException ex) {
                log.warn("Facebook lead auto-sync not started tenant {}: {}", tenantId, safeMsg(ex));
            }
        }
    }

    /** Periodic refresh for connected Pages every 5 minutes (fixedDelay: 5 min after the previous sweep finishes); background + one-at-a-time per tenant. */
    @Scheduled(fixedDelay = 300000L, initialDelay = 120000L)
    public void syncDue() {
        for (CompanyChannel channel : channels.findByPlatform("facebook")) {
            if (channel == null || channel.getTenantId() == null || !channel.hasLogin()) {
                continue;
            }
            Tenant tenant = tenants.findById(channel.getTenantId()).orElse(null);
            if (tenant == null || !tenant.isActive() || tenant.isRemoved()) {
                continue;
            }
            try {
                startSync(tenant);
            } catch (RuntimeException ex) {
                log.warn("Facebook lead sync not started for {}: {}", tenant.getCode(), safeMsg(ex));
            }
        }
    }

    /**
     * Messenger display guarantee: every minute, pull recent conversations
     * (bounded 20x5) and idempotently upsert by mid. If a webhook was lost,
     * delayed in queue, or dropped after retries, the customer message still
     * appears in Chatbot within ~1 minute. Skips tenants whose full sync is
     * already running; never sends replies (webhook path owns replies, and
     * its mid check prevents answering an imported message twice).
     */
    @Scheduled(fixedDelay = 60000L, initialDelay = 45000L)
    public void syncConversationsDue() {
        for (CompanyChannel channel : channels.findByPlatform("facebook")) {
            if (channel == null || channel.getTenantId() == null || !channel.hasLogin()) {
                continue;
            }
            AtomicBoolean flag = running.get(channel.getTenantId());
            if (flag != null && flag.get()) {
                continue;
            }
            Tenant tenant = tenants.findById(channel.getTenantId()).orElse(null);
            if (tenant == null || !tenant.isActive() || tenant.isRemoved()) {
                continue;
            }
            try {
                String pageId = FacebookMessengerService.pageId(channel);
                String token = FacebookMessengerService.sendToken(channel);
                if (pageId == null || token == null) {
                    continue;
                }
                int[] r = syncConversations(tenant, pageId, token, 20, 5);
                if (r[1] > 0) {
                    log.info("Messenger 1-min fallback tenant={} imported={}", tenant.getCode(), r[1]);
                }
            } catch (RuntimeException ex) {
                Map<String, Object> last = new ConcurrentHashMap<String, Object>();
                last.put("at", Instant.now().toString());
                last.put("error", safeMsg(ex));
                lastConversationSync.put(tenant.getId(), last);
                log.warn("Messenger 1-min fallback failed for {}: {}", tenant.getCode(), safeMsg(ex));
            }
        }
    }

    /**
     * Leadgen webhook (object=page, entry.changes field=leadgen). Fetches the
     * submitted form answers when leads_retrieval is granted; until then the
     * fetch is rejected by Graph and nothing is stored — no fake leads.
     */
    public void handleLeadgenWebhook(String rawJson) {
        try {
            JsonNode root = mapper.readTree(rawJson == null ? "" : rawJson);
            for (JsonNode entry : root.path("entry")) {
                String pageId = text(entry, "id");
                for (JsonNode change : entry.path("changes")) {
                    if (!"leadgen".equals(text(change, "field"))) {
                        continue;
                    }
                    JsonNode value = change.path("value");
                    String leadgenId = text(value, "leadgen_id");
                    String formId = text(value, "form_id");
                    if (leadgenId.isEmpty() || pageId.isEmpty()) {
                        continue;
                    }
                    CompanyChannel row = messenger.findConnectedPage(pageId);
                    if (row == null || row.getTenantId() == null) {
                        continue;
                    }
                    Tenant tenant = tenants.findById(row.getTenantId()).orElse(null);
                    String token = FacebookMessengerService.sendToken(row);
                    if (tenant == null || token == null) {
                        continue;
                    }
                    importLeadgenLead(tenant, pageId, token, leadgenId, formId);
                }
            }
        } catch (Exception ex) {
            log.warn("Leadgen webhook handling failed: {}", ex.getMessage());
        }
    }

    public static boolean isLeadgen(String rawJson) {
        return rawJson != null && rawJson.contains("\"leadgen\"");
    }

    // --- Messenger conversations ---

    /** Returns {conversationsSeen, messagesImported}. */
    int[] syncConversations(Tenant tenant, String pageId, String token) {
        return syncConversations(tenant, pageId, token, MAX_CONVERSATIONS, MAX_MESSAGES_PER_CONVERSATION);
    }

    int[] syncConversations(Tenant tenant, String pageId, String token, int maxConversations, int maxMessages) {
        if (mock()) {
            return new int[]{0, 0};
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + pageId + "/conversations")
                .queryParam("platform", "messenger")
                .queryParam("fields", "id,updated_time,participants,messages.limit(" + maxMessages + "){id,message,from,created_time,attachments}")
                .queryParam("limit", String.valueOf(maxConversations))
                .queryParam("access_token", token)
                .build().encode().toUri();
        JsonNode data;
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
        } catch (Exception ex) {
            throw new IllegalStateException("Facebook conversation sync failed: " + safeMsg(ex), ex);
        }
        int conversations = 0;
        int messages = 0;
        if (data.isArray()) {
            for (JsonNode conv : data) {
                try {
                    int[] r = importConversation(tenant, pageId, conv);
                    conversations += r[0];
                    messages += r[1];
                } catch (RuntimeException ex) {
                    // One malformed conversation must not abort the rest.
                    log.warn("Messenger conversation import failed tenant {}: {}",
                            tenant.getCode(), safeMsg(ex));
                }
            }
        }
        Map<String, Object> last = new ConcurrentHashMap<String, Object>();
        last.put("at", Instant.now().toString());
        last.put("imported", Integer.valueOf(messages));
        lastConversationSync.put(tenant.getId(), last);
        return new int[]{conversations, messages};
    }

    /** Upsert one conversation node. Package-visible for tests. */
    int[] importConversation(Tenant tenant, String pageId, JsonNode conv) {
        String psid = "";
        String name = "";
        for (JsonNode p : conv.path("participants").path("data")) {
            String id = text(p, "id");
            if (!id.isEmpty() && !id.equals(pageId)) {
                psid = id;
                name = text(p, "name");
                break;
            }
        }
        if (psid.isEmpty()) {
            return new int[]{0, 0};
        }
        Instant updated = parseTime(text(conv, "updated_time"));
        Lead lead = upsertLead(tenant, psid, name, "Facebook Messenger", updated);
        int imported = 0;
        boolean sawSystem = false;
        JsonNode msgs = conv.path("messages").path("data");
        if (msgs.isArray()) {
            // Graph returns newest first; store oldest first so thread order reads naturally.
            for (int i = msgs.size() - 1; i >= 0; i--) {
                JsonNode m = msgs.get(i);
                String mid = text(m, "id");
                String systemBody = MetaSystemEvent.systemBody(m);
                boolean system = systemBody != null;
                sawSystem = sawSystem || system;
                String body = system ? systemBody : InstagramSyncService.messageBody(m);
                String fromId = text(m.path("from"), "id");
                if (mid.isEmpty() || body.isEmpty()) {
                    continue;
                }
                java.util.Optional<ChatLog> existing =
                        chatLogs.findFirstByTenantIdAndExternalId(tenant.getId(), mid);
                if (existing.isPresent()) {
                    if (system) {
                        reclassifySystemRow(existing.get(), systemBody);
                    }
                    continue;
                }
                if (chatLogs.existsByTenantIdAndOutboundExternalId(tenant.getId(), mid)) {
                    continue;
                }
                boolean fromCustomer = !pageId.equals(fromId);
                if (!system && !fromCustomer && claimRecordedReply(tenant.getId(), psid, body, mid,
                        parseTime(text(m, "created_time")))) {
                    // Page-sent copy of ONE bot/staff reply already recorded:
                    // claim that row with this mid. Further identical sends
                    // are genuine repeats and import normally.
                    continue;
                }
                ChatLog row = new ChatLog();
                row.setTenantId(tenant.getId());
                row.setWaUser(psid);
                row.setExternalId(mid);
                if (system) {
                    row.setQuestion(MetaSystemEvent.QUESTION_MARKER);
                    row.setAnswer(body);
                    row.setOutcome(MetaSystemEvent.OUTCOME);
                } else {
                    row.setQuestion(fromCustomer ? body : "");
                    row.setAnswer(fromCustomer ? "" : body);
                    row.setOutcome("imported");
                }
                row.setEmotion("neutral");
                row.setCreatedAt(parseTime(text(m, "created_time")));
                chatLogs.save(row);
                imported++;
            }
        }
        if (sawSystem) {
            repairSystemCapturedDate(lead);
        }
        if (lead.getLastMessageAt() == null || updated.isAfter(lead.getLastMessageAt())) {
            lead.setLastMessageAt(updated);
            leads.save(lead);
        }
        return new int[]{1, imported};
    }

    /**
     * Claim one already-recorded bot/staff reply for this Graph copy by
     * stamping its outbound mid. Returns false when every identical recorded
     * reply is already claimed — then this send is a genuine repeat.
     */
    boolean claimRecordedReply(Long tenantId, String psid, String body, String mid, Instant at) {
        if (body == null || body.trim().isEmpty()) {
            return false;
        }
        Instant when = at == null ? Instant.now() : at;
        java.util.List<ChatLog> candidates = chatLogs.findIdenticalRecordedAnswersInWindow(
                tenantId, psid, java.util.Arrays.asList(body, "[staff] " + body),
                when.minusSeconds(900), when.plusSeconds(900));
        if (candidates == null) {
            return false;
        }
        for (ChatLog candidate : candidates) {
            if (candidate.getOutboundExternalId() == null
                    || candidate.getOutboundExternalId().trim().isEmpty()) {
                candidate.setOutboundExternalId(mid);
                chatLogs.save(candidate);
                return true;
            }
        }
        return false;
    }

    /** Legacy row imported as a customer/bot turn -> centred system line. */
    void reclassifySystemRow(ChatLog row, String systemBody) {
        if (row == null || systemBody == null) {
            return;
        }
        boolean changed = !MetaSystemEvent.QUESTION_MARKER.equals(row.getQuestion())
                || !systemBody.equals(row.getAnswer())
                || !MetaSystemEvent.OUTCOME.equals(row.getOutcome());
        if (!changed) {
            return;
        }
        row.setQuestion(MetaSystemEvent.QUESTION_MARKER);
        // Drops any bot answer wrongly attached to Meta's notice; Business
        // Suite never showed such a reply in the thread.
        row.setAnswer(systemBody);
        row.setOutcome(MetaSystemEvent.OUTCOME);
        row.setEmotion("neutral");
        chatLogs.save(row);
    }

    /** Clear a preferred date extracted from Meta's call-window notice. */
    void repairSystemCapturedDate(Lead lead) {
        if (lead == null) {
            return;
        }
        boolean changed = false;
        if (isSystemDerivedDate(lead.getPreferredDay())) {
            lead.setPreferredDay(null);
            changed = true;
        }
        if (isSystemDerivedDate(lead.getPreferredSlot())) {
            lead.setPreferredSlot(null);
            changed = true;
        }
        if (changed) {
            leads.save(lead);
        }
    }

    static boolean isSystemDerivedDate(String value) {
        return value != null && value.trim().toLowerCase(java.util.Locale.ROOT)
                .matches("^within the next\\s+\\d+\\s+days?.*");
    }

    // --- Comments -> leads ---

    int leadsFromComments(Tenant tenant, String pageId) {
        int created = 0;
        List<SocialComment> rows = comments.findByTenantIdOrderByCommentedAtDesc(
                tenant.getId(), PageRequest.of(0, MAX_COMMENT_LEADS));
        for (SocialComment c : rows) {
            if (c.getPlatform() != com.clinicbot.domain.SocialPlatform.FACEBOOK
                    || c.isFromPage() || blank(c.getAuthorId()) || pageId.equals(c.getAuthorId())) {
                continue;
            }
            String key = "fb-comment:" + c.getAuthorId();
            boolean existed = leads.findByTenantIdAndWaUser(tenant.getId(), key).isPresent();
            upsertLead(tenant, key, c.getAuthorName(), "Facebook comment",
                    c.getCommentedAt() == null ? Instant.now() : c.getCommentedAt());
            if (!existed) {
                created++;
            }
        }
        return created;
    }

    // --- Lead Ads (gated) ---

    Map<String, Object> syncLeadAdsForms(Tenant tenant, String pageId, String token) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (mock()) {
            out.put("leadAdsAccess", "gated");
            out.put("leadAdsSynced", Integer.valueOf(0));
            return out;
        }
        try {
            URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + pageId + "/leadgen_forms")
                    .queryParam("fields", "id,name,status")
                    .queryParam("limit", String.valueOf(MAX_LEADGEN_FORMS))
                    .queryParam("access_token", token)
                    .build().encode().toUri();
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
            int synced = 0;
            boolean leadsBlocked = false;
            if (data.isArray()) {
                for (JsonNode form : data) {
                    int n = syncFormLeads(tenant, pageId, token, text(form, "id"), text(form, "name"));
                    if (n < 0) {
                        leadsBlocked = true;
                    } else {
                        synced += n;
                    }
                }
            }
            // Forms readable but lead fetch rejected = token has the scope
            // yet Lead Access is not assigned to this app for the Page.
            out.put("leadAdsAccess", leadsBlocked ? "leads_blocked" : "granted");
            out.put("leadAdsSynced", Integer.valueOf(synced));
        } catch (Exception ex) {
            // Token lacks leads_retrieval (reconnect needed), the Capture
            // leads use case is missing, or no app role/Page task: test
            // setup incomplete, not an Advanced Access verdict.
            log.info("Lead Ads forms not accessible for {} yet: {}", tenant.getCode(), safeMsg(ex));
            out.put("leadAdsAccess", "gated");
            out.put("leadAdsSynced", Integer.valueOf(0));
        }
        return out;
    }

    private int syncFormLeads(Tenant tenant, String pageId, String token, String formId, String formName) {
        if (formId.isEmpty()) {
            return 0;
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + formId + "/leads")
                .queryParam("fields", "id,created_time,field_data")
                .queryParam("limit", String.valueOf(MAX_LEADS_PER_FORM))
                .queryParam("access_token", token)
                .build().encode().toUri();
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
            int n = 0;
            if (data.isArray()) {
                for (JsonNode node : data) {
                    if (storeLeadgenNode(tenant, node, formName)) {
                        n++;
                    }
                }
            }
            return n;
        } catch (Exception ex) {
            log.info("Lead Ads form leads not accessible for {} yet: {}", tenant.getCode(), safeMsg(ex));
            return -1;
        }
    }

    private boolean importLeadgenLead(Tenant tenant, String pageId, String token,
                                      String leadgenId, String formId) {
        try {
            URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + leadgenId)
                    .queryParam("fields", "id,created_time,field_data,form_id")
                    .queryParam("access_token", token)
                    .build().encode().toUri();
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode node = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
            return storeLeadgenNode(tenant, node, formId.isEmpty() ? "Lead Ads form" : "Lead Ads form " + formId);
        } catch (Exception ex) {
            log.info("Leadgen lead {} not fetchable yet (leads_retrieval pending): {}",
                    leadgenId, safeMsg(ex));
            return false;
        }
    }

    /** Store one Lead Ads submission as a CRM lead. Dedupe by tenant + fb-lead:{id}. */
    boolean storeLeadgenNode(Tenant tenant, JsonNode node, String formName) {
        String id = text(node, "id");
        if (id.isEmpty()) {
            return false;
        }
        String waUser = "fb-lead:" + id;
        boolean existed = leads.findByTenantIdAndWaUser(tenant.getId(), waUser).isPresent();
        String name = "";
        String phone = "";
        StringBuilder answers = new StringBuilder();
        for (JsonNode field : node.path("field_data")) {
            String key = text(field, "name");
            String value = "";
            JsonNode values = field.path("values");
            if (values.isArray() && values.size() > 0) {
                value = values.get(0).asText("");
            }
            if (key.contains("name") && name.isEmpty()) {
                name = value;
            }
            if ((key.contains("phone") || key.contains("mobile")) && phone.isEmpty()) {
                phone = value;
            }
            if (answers.length() > 0) {
                answers.append(", ");
            }
            answers.append('"').append(key.replace("\"", "'")).append("\":\"")
                    .append(value.replace("\\", "\\\\").replace("\"", "'")).append('"');
        }
        Lead lead = upsertLead(tenant, waUser, name, "Facebook Lead Ads",
                parseTime(text(node, "created_time")));
        if (!phone.isEmpty() && blank(lead.getPhone())) {
            lead.setPhone(phone.length() > 64 ? phone.substring(0, 64) : phone);
        }
        lead.setCampaign(formName == null || formName.isEmpty() ? "Facebook Lead Ads" : formName);
        if (answers.length() > 0) {
            lead.setCustomAnswers("{" + answers + "}");
        }
        leads.save(lead);
        return !existed;
    }

    // --- shared ---

    Lead upsertLead(Tenant tenant, String waUser, String name, String source, Instant when) {
        Lead lead = leads.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(waUser);
            lead.setStatus(LeadStatus.NEW);
            lead.setCreatedAt(when == null ? Instant.now() : when);
            lead.setLastMessageAt(when == null ? Instant.now() : when);
        }
        lead.setChannel("facebook");
        if (!blank(name) && blank(lead.getName())) {
            lead.setName(name.length() > 128 ? name.substring(0, 128) : name);
        }
        if (blank(lead.getReferralSource())) {
            lead.setReferralSource(source);
        }
        return leads.save(lead);
    }

    private CompanyChannel requireChannel(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            throw new IllegalStateException("Company is required.");
        }
        CompanyChannel row = messenger.channelFor(tenant);
        if (row == null || FacebookMessengerService.pageId(row) == null
                || FacebookMessengerService.sendToken(row) == null) {
            throw new IllegalStateException("Facebook Page is not connected for this company.");
        }
        return row;
    }

    private boolean mock() {
        return appProperties.getMockMeta().isEnabled() || appProperties.getMockSocial().isEnabled();
    }

    static Instant parseTime(String raw) {
        if (blank(raw)) {
            return Instant.now();
        }
        try {
            String n = raw.trim();
            if (n.matches(".*[+-]\\d{4}$")) {
                n = n.substring(0, n.length() - 2) + ":" + n.substring(n.length() - 2);
            }
            return java.time.OffsetDateTime.parse(n).toInstant();
        } catch (DateTimeParseException ex) {
            try {
                return Instant.parse(raw.replace("+0000", "Z"));
            } catch (RuntimeException ignored) {
                return Instant.now();
            }
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        String v = node.path(field).asText("");
        return v == null ? "" : v.trim();
    }

    private static boolean blank(String v) {
        return v == null || v.trim().isEmpty();
    }

    /** ConcurrentHashMap job maps reject nulls; status maps contain them. */
    static void putAllNonNull(Map<String, Object> target, Map<String, Object> source) {
        if (target == null || source == null) {
            return;
        }
        for (Map.Entry<String, Object> e : source.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                target.put(e.getKey(), e.getValue());
            }
        }
    }

    static String safeMsg(Exception ex) {
        String m = ex == null ? null : ex.getMessage();
        if (m == null || m.trim().isEmpty()) {
            // Never surface a bare exception class name to the portal.
            return "Unexpected sync error"
                    + (ex == null ? "" : " (" + ex.getClass().getSimpleName() + ")")
                    + " — please retry Sync; if it repeats, reconnect Facebook "
                    + "as the Page admin and try again.";
        }
        // Graph errors can echo request URLs; never surface a token.
        return m.replaceAll("access_token=[^&\\s\"]+", "access_token=***");
    }
}
