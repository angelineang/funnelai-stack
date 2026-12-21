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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Imports Facebook Page leads into CRM under the core permissions already
 * requested (pages_messaging / pages_read_engagement / pages_read_user_content):
 * existing Messenger conversations and Page post comments become tenant-scoped
 * Lead rows (channel=facebook, deduped by tenant+PSID/author id), and imported
 * messages land in chat_log deduped by external message id so they show in the
 * Chatbot inbox and CRM thread.
 *
 * Lead Ads form submissions need leads_retrieval Advanced Access, which is in
 * the separate ads submission. The leadgen webhook + form fetch below are
 * ready but gated: without that permission Graph rejects the fetch and we
 * report leadAdsAccess=gated instead of faking data.
 */
@Service
public class FacebookLeadSyncService {

    private static final Logger log = LoggerFactory.getLogger(FacebookLeadSyncService.class);
    private static final String GRAPH = "https://graph.facebook.com/v21.0";
    public static final String LEAD_ADS_GATED_MESSAGE =
            "Lead Ads sync needs leads_retrieval Advanced Access (ads submission). "
                    + "Messenger and comment leads sync now; Lead Ads form leads will sync once Meta approves that permission.";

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
        this.restTemplate = restTemplate;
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
        out.put("leadAdsAccess", connected ? "gated" : "not_connected");
        out.put("leadAdsMessage", LEAD_ADS_GATED_MESSAGE);
        return out;
    }

    /**
     * Manual sync: Messenger conversations + comments (via existing comment
     * sync) -> leads. Lead Ads forms are attempted and reported gated when
     * Graph rejects for missing leads_retrieval.
     */
    @Transactional
    public Map<String, Object> sync(Tenant tenant) {
        CompanyChannel row = requireChannel(tenant);
        String pageId = FacebookMessengerService.pageId(row);
        String token = FacebookMessengerService.sendToken(row);
        int[] conv = syncConversations(tenant, pageId, token);
        int commentLeads = 0;
        try {
            socialCommentService.syncComments(tenant);
        } catch (RuntimeException ex) {
            log.warn("Facebook comment sync during lead sync failed for {}: {}",
                    tenant.getCode(), ex.getMessage());
        }
        commentLeads = leadsFromComments(tenant, pageId);
        Map<String, Object> leadAds = syncLeadAdsForms(tenant, pageId, token);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("synced", Integer.valueOf(conv[0] + commentLeads));
        out.put("conversations", Integer.valueOf(conv[0]));
        out.put("messagesImported", Integer.valueOf(conv[1]));
        out.put("commentLeads", Integer.valueOf(commentLeads));
        out.putAll(leadAds);
        out.putAll(statusFor(tenant));
        if ("gated".equals(String.valueOf(leadAds.get("leadAdsAccess")))) {
            out.put("message", LEAD_ADS_GATED_MESSAGE);
        }
        return out;
    }

    /** Fire-and-forget after Facebook Connect so existing conversations appear without a click. */
    public void syncAsync(final Long tenantId) {
        if (tenantId == null) {
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Tenant tenant = tenants.findById(tenantId).orElse(null);
                    if (tenant != null) {
                        sync(tenant);
                    }
                } catch (RuntimeException ex) {
                    log.warn("Facebook lead auto-sync failed tenant {}: {}", tenantId, ex.getMessage());
                }
            }
        }, "fb-lead-sync-" + tenantId);
        t.setDaemon(true);
        t.start();
    }

    /** Periodic refresh for connected Pages (comments already sync every 30s in SocialCommentService). */
    @Scheduled(fixedDelay = 600000L, initialDelay = 120000L)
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
                sync(tenant);
            } catch (RuntimeException ex) {
                log.warn("Facebook lead sync failed for {}: {}", tenant.getCode(), ex.getMessage());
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
        if (mock()) {
            return new int[]{0, 0};
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + pageId + "/conversations")
                .queryParam("platform", "messenger")
                .queryParam("fields", "id,updated_time,participants,messages.limit(10){id,message,from,created_time}")
                .queryParam("limit", "50")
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
                int[] r = importConversation(tenant, pageId, conv);
                conversations += r[0];
                messages += r[1];
            }
        }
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
        JsonNode msgs = conv.path("messages").path("data");
        if (msgs.isArray()) {
            // Graph returns newest first; store oldest first so thread order reads naturally.
            for (int i = msgs.size() - 1; i >= 0; i--) {
                JsonNode m = msgs.get(i);
                String mid = text(m, "id");
                String body = text(m, "message");
                String fromId = text(m.path("from"), "id");
                if (mid.isEmpty() || body.isEmpty()) {
                    continue;
                }
                if (chatLogs.existsByTenantIdAndExternalId(tenant.getId(), mid)) {
                    continue;
                }
                ChatLog row = new ChatLog();
                row.setTenantId(tenant.getId());
                row.setWaUser(psid);
                row.setExternalId(mid);
                boolean fromCustomer = !pageId.equals(fromId);
                row.setQuestion(fromCustomer ? body : "");
                row.setAnswer(fromCustomer ? "" : body);
                row.setEmotion("neutral");
                row.setOutcome("imported");
                row.setCreatedAt(parseTime(text(m, "created_time")));
                chatLogs.save(row);
                imported++;
            }
        }
        if (lead.getLastMessageAt() == null || updated.isAfter(lead.getLastMessageAt())) {
            lead.setLastMessageAt(updated);
            leads.save(lead);
        }
        return new int[]{1, imported};
    }

    // --- Comments -> leads ---

    int leadsFromComments(Tenant tenant, String pageId) {
        int created = 0;
        List<SocialComment> rows = comments.findByTenantIdOrderByCommentedAtDesc(
                tenant.getId(), PageRequest.of(0, 200));
        for (SocialComment c : rows) {
            if (c.isFromPage() || blank(c.getAuthorId()) || pageId.equals(c.getAuthorId())) {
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
                    .queryParam("access_token", token)
                    .build().encode().toUri();
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
            int synced = 0;
            if (data.isArray()) {
                for (JsonNode form : data) {
                    synced += syncFormLeads(tenant, pageId, token, text(form, "id"), text(form, "name"));
                }
            }
            out.put("leadAdsAccess", "granted");
            out.put("leadAdsSynced", Integer.valueOf(synced));
        } catch (Exception ex) {
            // Missing leads_retrieval (ads submission) is the expected state today.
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
                .queryParam("limit", "50")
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
            return 0;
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

    private static String safeMsg(Exception ex) {
        String m = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        // Graph errors can echo request URLs; never surface a token.
        return m.replaceAll("access_token=[^&\\s]+", "access_token=***");
    }
}
