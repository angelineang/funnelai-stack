package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Instagram comments + DMs into CRM/inbox, mirroring FacebookLeadSyncService.
 * Uses the instagram_manage_comments / instagram_manage_messages scopes
 * already requested on Instagram Connect (Facebook Login -> Page -> linked
 * IG professional account). Media endpoint covers posts, reels and videos.
 * Commenters become leads keyed ig-comment:{username} (not DM-replyable);
 * DM senders become leads keyed by IGSID (replyable via the Page messages
 * endpoint). Bounded, background, one run per tenant, no transaction across
 * Graph calls, tokens never logged.
 */
@Service
public class InstagramSyncService {
    private VoiceNoteService voiceNoteService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVoiceNoteService(VoiceNoteService voiceNoteService) { this.voiceNoteService = voiceNoteService; }

    private static final Logger log = LoggerFactory.getLogger(InstagramSyncService.class);
    private static final String GRAPH = "https://graph.facebook.com/v21.0";
    static final int MAX_MEDIA = 20;
    static final int MAX_COMMENTS_PER_MEDIA = 40;
    static final int MAX_CONVERSATIONS = 50;
    static final int MAX_MESSAGES_PER_CONVERSATION = 10;

    private final CompanyChannelRepository channels;
    private final LeadRepository leads;
    private final ChatLogRepository chatLogs;
    private final SocialCommentRepository comments;
    private final SocialPostRepository socialPosts;
    private final TenantRepository tenants;
    private final CustomerMessageService customerMessageService;
    private final AppProperties appProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ConcurrentHashMap<Long, Map<String, Object>> jobs =
            new ConcurrentHashMap<Long, Map<String, Object>>();
    private final ConcurrentHashMap<Long, AtomicBoolean> running =
            new ConcurrentHashMap<Long, AtomicBoolean>();

    public InstagramSyncService(CompanyChannelRepository channels,
                                LeadRepository leads,
                                ChatLogRepository chatLogs,
                                SocialCommentRepository comments,
                                SocialPostRepository socialPosts,
                                TenantRepository tenants,
                                CustomerMessageService customerMessageService,
                                AppProperties appProperties,
                                RestTemplate restTemplate) {
        this.channels = channels;
        this.leads = leads;
        this.chatLogs = chatLogs;
        this.comments = comments;
        this.socialPosts = socialPosts;
        this.tenants = tenants;
        this.customerMessageService = customerMessageService;
        this.appProperties = appProperties;
        this.restTemplate = FacebookLeadSyncService.graphTemplate(restTemplate);
    }

    public CompanyChannel channelFor(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return null;
        }
        CompanyChannel row = channels.findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
        return row != null && row.hasLogin() ? row : null;
    }

    public Map<String, Object> statusFor(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        CompanyChannel row = channelFor(tenant);
        out.put("instagramConnected", Boolean.valueOf(row != null));
        out.put("instagramAccountName", row == null ? null : row.getAccountName());
        // Combined FB+IG state + historical labelling: a disconnected IG
        // row keeps identity/last-synced; counts stay, labelled historical.
        if (tenant != null && tenant.getId() != null) {
            CompanyChannel igRow = channels.findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
            CompanyChannel fbRow = channels.findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
            out.put("facebookConnected", Boolean.valueOf(fbRow != null && fbRow.hasLogin()));
            out.put("instagramLastSyncedAt", igRow == null || igRow.getSyncedAt() == null
                    ? null : igRow.getSyncedAt().toString());
            out.put("instagramHistoricalAccountName", igRow == null ? null : igRow.getAccountName());
            String note = igRow == null ? null : igRow.getConnectionNote();
            if ((note == null || note.trim().isEmpty()) && fbRow != null) {
                note = fbRow.getConnectionNote();
            }
            out.put("instagramConnectionNote", note);
        }
        out.put("instagramLeadCount", Long.valueOf(tenant == null || tenant.getId() == null
                ? 0L : leads.countByTenantIdAndChannel(tenant.getId(), "instagram")));
        // Surface the silent-0 root cause: IG connected via a Facebook login
        // that never granted instagram_manage_messages can read media but
        // DM sync imports nothing. Granted scopes are persisted on the
        // channel, so this survives restarts (unlike the in-memory job).
        boolean dmMissing = row != null && missingDmPermission(row.getGrantedScopes());
        out.put("instagramDmPermissionMissing", Boolean.valueOf(dmMissing));
        String syncError = null;
        if (tenant != null && tenant.getId() != null) {
            Map<String, Object> job = jobs.get(tenant.getId());
            if (job != null) {
                out.put("instagramSyncJob", new LinkedHashMap<String, Object>(job));
                Object errors = job.get("errors");
                if (errors instanceof List && !((List<?>) errors).isEmpty()) {
                    syncError = String.valueOf(((List<?>) errors).get(0));
                } else if (job.get("error") != null) {
                    syncError = String.valueOf(job.get("error"));
                }
            }
        }
        if (dmMissing) {
            syncError = DM_PERMISSION_MESSAGE;
        }
        if (syncError != null) {
            out.put("instagramSyncError", syncError);
        }
        return out;
    }

    public Map<String, Object> startSync(final Tenant tenant) {
        requireChannel(tenant);
        final Long tenantId = tenant.getId();
        AtomicBoolean flag = running.computeIfAbsent(tenantId, k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            Map<String, Object> out = statusFor(tenant);
            out.put("syncStarted", Boolean.FALSE);
            out.put("message", "Instagram sync is already running in the background.");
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
                    job.putAll(sync(fresh));
                    job.put("status", "done");
                } catch (RuntimeException ex) {
                    job.put("status", "failed");
                    job.put("error", safeMsg(ex));
                    log.warn("Instagram sync failed tenant {}: {}", tenantId, safeMsg(ex));
                } finally {
                    job.put("finishedAt", Instant.now().toString());
                    job.put("durationMs", Long.valueOf(System.currentTimeMillis() - started));
                    flag.set(false);
                }
            }
        }, "ig-sync-" + tenantId);
        t.setDaemon(true);
        t.start();
        Map<String, Object> out = statusFor(tenant);
        out.put("syncStarted", Boolean.TRUE);
        out.put("instagramSyncJob", new LinkedHashMap<String, Object>(job));
        return out;
    }

    public void syncAsync(Long tenantId) {
        if (tenantId == null) {
            return;
        }
        Tenant tenant = tenants.findById(tenantId).orElse(null);
        if (tenant != null) {
            try {
                startSync(tenant);
            } catch (RuntimeException ex) {
                log.warn("Instagram auto-sync not started tenant {}: {}", tenantId, safeMsg(ex));
            }
        }
    }

    @Scheduled(fixedDelay = 600000L, initialDelay = 180000L)
    public void syncDue() {
        for (CompanyChannel channel : channels.findByPlatform("instagram")) {
            if (channel == null || channel.getTenantId() == null || !channel.hasLogin()) {
                continue;
            }
            Tenant tenant = tenants.findById(channel.getTenantId()).orElse(null);
            if (tenant == null || !tenant.isActive() || tenant.isRemoved()) {
                continue;
            }
            syncAsync(tenant.getId());
        }
    }

    /** Synchronous body; phases isolated, partial counts returned. */
    public Map<String, Object> sync(Tenant tenant) {
        CompanyChannel row = requireChannel(tenant);
        String igId = row.getAccountId();
        String pageId = row.getPageId();
        String token = firstPresent(row.getPageAccessToken(), row.getAccessToken());
        List<String> errors = new ArrayList<String>();
        int[] commentResult = new int[]{0, 0};
        int[] convResult = new int[]{0, 0};
        try {
            commentResult = syncMediaComments(tenant, row, igId, token);
        } catch (RuntimeException ex) {
            errors.add("comments: " + safeMsg(ex));
            log.warn("Instagram comment sync failed for {}: {}", tenant.getCode(), safeMsg(ex));
        }
        if (blank(pageId)) {
            // Never silently skip DMs: a channel without a Page id cannot
            // read IG conversations at all.
            errors.add("conversations: Instagram channel has no linked Facebook Page ID stored. "
                    + "Reconnect Facebook as the Page admin (grant instagram_basic + "
                    + "instagram_manage_messages), then Sync Instagram leads again.");
        } else {
            try {
                convResult = syncConversations(tenant, igId, pageId, token);
            } catch (RuntimeException ex) {
                errors.add("conversations: " + explainConversationError(ex));
                log.warn("Instagram conversation sync failed for {}: {}", tenant.getCode(), safeMsg(ex));
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("commentsSeen", Integer.valueOf(commentResult[0]));
        out.put("commentLeads", Integer.valueOf(commentResult[1]));
        out.put("conversations", Integer.valueOf(convResult[0]));
        out.put("messagesImported", Integer.valueOf(convResult[1]));
        if (!errors.isEmpty()) {
            out.put("partial", Boolean.TRUE);
            out.put("errors", errors);
        }
        out.putAll(statusFor(tenant));
        return out;
    }

    /** Returns {commentsSeen, newCommentLeads}. Media covers posts/reels/videos. */
    int[] syncMediaComments(Tenant tenant, CompanyChannel row, String igId, String token) {
        if (mock()) {
            return new int[]{0, 0};
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + igId + "/media")
                .queryParam("fields", "id,caption,timestamp,permalink,media_url,thumbnail_url,media_type,"
                        + "comments_count,like_count,comments.limit(" + MAX_COMMENTS_PER_MEDIA
                        + "){id,text,username,timestamp}")
                .queryParam("limit", String.valueOf(MAX_MEDIA))
                .queryParam("access_token", token)
                .build().encode().toUri();
        JsonNode data;
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
        } catch (Exception ex) {
            throw new IllegalStateException("Instagram comment sync failed: " + safeMsg(ex), ex);
        }
        int seen = 0;
        int newLeads = 0;
        if (data.isArray()) {
            for (JsonNode media : data) {
                upsertMediaPost(tenant, media);
                int[] r = importMediaComments(tenant, row, text(media, "id"), media.path("comments").path("data"));
                seen += r[0];
                newLeads += r[1];
            }
        }
        return new int[]{seen, newLeads};
    }

    /** Package-visible for tests. */
    int[] importMediaComments(Tenant tenant, CompanyChannel row, String mediaId, JsonNode commentNodes) {
        int seen = 0;
        int newLeads = 0;
        if (commentNodes == null || !commentNodes.isArray()) {
            return new int[]{0, 0};
        }
        String ownUsername = row == null || row.getAccountName() == null ? ""
                : row.getAccountName().replace("@", "").trim();
        for (JsonNode node : commentNodes) {
            String commentId = text(node, "id");
            String username = text(node, "username");
            if (blank(commentId)) {
                continue;
            }
            seen++;
            boolean fromOwn = !blank(username) && username.equalsIgnoreCase(ownUsername);
            SocialComment existing = comments.findByExternalCommentId(commentId).orElse(null);
            if (existing != null) {
                existing.setMessage(text(node, "text"));
                existing.setExternalPostId(mediaId);
                existing.setFromPage(fromOwn);
                if (fromOwn && existing.getReplyStatus() == SocialCommentStatus.PENDING) {
                    existing.setReplyStatus(SocialCommentStatus.SKIPPED);
                }
                existing.setSyncedAt(Instant.now());
                comments.save(existing);
            }
            if (existing == null) {
                SocialComment c = new SocialComment();
                c.setTenantId(tenant.getId());
                c.setPlatform(SocialPlatform.INSTAGRAM);
                c.setExternalPostId(mediaId);
                c.setExternalCommentId(commentId);
                c.setAuthorId(username);
                c.setAuthorName(blank(username) ? null : "@" + username);
                c.setMessage(text(node, "text"));
                c.setFromPage(fromOwn);
                c.setReplyStatus(fromOwn ? SocialCommentStatus.SKIPPED : SocialCommentStatus.PENDING);
                c.setCommentedAt(FacebookLeadSyncService.parseTime(text(node, "timestamp")));
                c.setSyncedAt(Instant.now());
                comments.save(c);
            }
            if (!fromOwn && !blank(username)) {
                String key = "ig-comment:" + username.toLowerCase();
                boolean existed = leads.findByTenantIdAndWaUser(tenant.getId(), key).isPresent();
                upsertLead(tenant, key, "@" + username, "Instagram comment",
                        FacebookLeadSyncService.parseTime(text(node, "timestamp")));
                if (!existed) {
                    newLeads++;
                }
            }
        }
        return new int[]{seen, newLeads};
    }


    /** Upsert one real IG media item as a post (dedupe tenant+external id). */
    boolean upsertMediaPost(Tenant tenant, JsonNode media) {
        String mediaId = text(media, "id");
        if (blank(mediaId) || socialPosts == null) {
            return false;
        }
        SocialPost row = socialPosts.findByTenantIdAndExternalPostId(tenant.getId(), mediaId).orElse(null);
        boolean created = row == null;
        if (created) {
            row = new SocialPost();
            row.setTenantId(tenant.getId());
            row.setPlatform(SocialPlatform.INSTAGRAM);
            row.setExternalPostId(mediaId);
            row.setSource("instagram-media");
        }
        String caption = text(media, "caption");
        if (!blank(caption)) {
            row.setCaption(caption);
        } else if (created) {
            row.setCaption("(no caption)");
        }
        String thumb = text(media, "thumbnail_url");
        String mediaUrl = blank(thumb) ? text(media, "media_url") : thumb;
        if (!blank(mediaUrl)) {
            if (mediaUrl.length() <= 2048) { row.setMediaUrl(mediaUrl); } // never truncate signed CDN URL
        }
        String permalink = text(media, "permalink");
        if (!blank(permalink)) {
            if (permalink.length() <= 2048) { row.setPermalink(permalink); }
        }
        Instant when = FacebookLeadSyncService.parseTime(text(media, "timestamp"));
        row.setPostedAt(when);
        if (row.getScheduledAt() == null) {
            row.setScheduledAt(when);
        }
        row.setStatus(SocialPostStatus.POSTED);
        if (media.has("comments_count")) {
            row.setCommentCount(Integer.valueOf(media.path("comments_count").asInt()));
        }
        if (media.has("like_count") && !media.path("like_count").isNull()) {
            row.setLikeCount(Integer.valueOf(media.path("like_count").asInt()));
        }
        socialPosts.save(row);
        return created;
    }

    /** Returns {conversationsSeen, messagesImported}. */
    int[] syncConversations(Tenant tenant, String igId, String pageId, String token) {
        if (mock()) {
            return new int[]{0, 0};
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + pageId + "/conversations")
                .queryParam("platform", "instagram")
                .queryParam("fields", "id,updated_time,participants,messages.limit("
                        + MAX_MESSAGES_PER_CONVERSATION + "){id,message,from,created_time}")
                .queryParam("limit", String.valueOf(MAX_CONVERSATIONS))
                .queryParam("access_token", token)
                .build().encode().toUri();
        JsonNode data;
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
        } catch (Exception ex) {
            throw new IllegalStateException("Instagram conversation sync failed: " + safeMsg(ex), ex);
        }
        int conversations = 0;
        int messages = 0;
        if (data.isArray()) {
            for (JsonNode conv : data) {
                int[] r = importConversation(tenant, igId, pageId, conv);
                conversations += r[0];
                messages += r[1];
            }
        }
        return new int[]{conversations, messages};
    }

    /** Package-visible for tests. */
    int[] importConversation(Tenant tenant, String igId, String pageId, JsonNode conv) {
        String igsid = "";
        String name = "";
        for (JsonNode p : conv.path("participants").path("data")) {
            String id = text(p, "id");
            if (!id.isEmpty() && !id.equals(igId) && !id.equals(pageId)) {
                igsid = id;
                name = text(p, "name");
                if (name.isEmpty()) {
                    name = text(p, "username");
                }
                break;
            }
        }
        if (igsid.isEmpty()) {
            return new int[]{0, 0};
        }
        Instant updated = FacebookLeadSyncService.parseTime(text(conv, "updated_time"));
        Lead lead = upsertLead(tenant, igsid, name, "Instagram DM", updated);
        int imported = 0;
        JsonNode msgs = conv.path("messages").path("data");
        if (msgs.isArray()) {
            for (int i = msgs.size() - 1; i >= 0; i--) {
                JsonNode m = msgs.get(i);
                String mid = text(m, "id");
                String body = text(m, "message");
                String fromId = text(m.path("from"), "id");
                if (mid.isEmpty() || body.isEmpty()
                        || chatLogs.existsByTenantIdAndExternalId(tenant.getId(), mid)
                        || chatLogs.existsByTenantIdAndOutboundExternalId(tenant.getId(), mid)) {
                    continue;
                }
                boolean fromCustomerEarly = !igId.equals(fromId) && !pageId.equals(fromId);
                if (!fromCustomerEarly) {
                    Instant at = FacebookLeadSyncService.parseTime(text(m, "created_time"));
                    Instant when = at == null ? Instant.now() : at;
                    if (chatLogs.countIdenticalAnswerInWindow(tenant.getId(), igsid,
                            java.util.Arrays.asList(body, "[staff] " + body),
                            when.minusSeconds(900), when.plusSeconds(900)) > 0) {
                        continue;
                    }
                }
                ChatLog row = new ChatLog();
                row.setTenantId(tenant.getId());
                row.setWaUser(igsid);
                row.setExternalId(mid);
                boolean fromCustomer = !igId.equals(fromId) && !pageId.equals(fromId);
                row.setQuestion(fromCustomer ? body : "");
                row.setAnswer(fromCustomer ? "" : body);
                row.setEmotion("neutral");
                row.setOutcome("imported");
                row.setCreatedAt(FacebookLeadSyncService.parseTime(text(m, "created_time")));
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

    // --- Instagram DM webhook (object=instagram, entry.messaging) ---

    public static boolean isInstagram(String rawJson) {
        return rawJson != null && rawJson.contains("\"object\":\"instagram\"")
                || rawJson != null && rawJson.contains("\"object\": \"instagram\"");
    }

    public void handleWebhookPayload(String rawJson) {
        try {
            for (FacebookMessengerPayload.Event event : FacebookMessengerPayload.parse(rawJson)) {
                accept(event);
            }
        } catch (Exception e) {
            log.error("Failed handling Instagram webhook", e);
        }
    }

    private void accept(FacebookMessengerPayload.Event event) {
        CompanyChannel row = null;
        for (CompanyChannel candidate : channels.findByPlatform("instagram")) {
            if (candidate != null && candidate.hasLogin()
                    && event.getPageId().equals(candidate.getAccountId())) {
                if (row != null) {
                    log.warn("Instagram message ignored; multiple companies own IG {}", event.getPageId());
                    return;
                }
                row = candidate;
            }
        }
        if (row == null || row.getTenantId() == null) {
            log.warn("Instagram message ignored; no company owns IG {}", event.getPageId());
            return;
        }
        Tenant tenant = tenants.findById(row.getTenantId()).orElse(null);
        if (tenant == null) {
            return;
        }
        final String pageId = row.getPageId();
        final String token = firstPresent(row.getPageAccessToken(), row.getAccessToken());
        final String senderId = event.getSenderId();
        if (blank(pageId) || blank(token) || mock()) {
            customerMessageService.storeWithoutReply(tenant, senderId, event.getText(), "instagram");
            return;
        }
        String text = event.getText();
        byte[] voiceBytes = null;
        if ("audio".equals(event.getAttachmentType()) && voiceNoteService != null) {
            voiceBytes = voiceNoteService.downloadMetaAudio(event.getAttachmentUrl());
            String heard = voiceBytes == null ? "" : voiceNoteService.transcribe(tenant, voiceBytes, "audio/mp4");
            if (heard != null && !heard.trim().isEmpty()) text = heard.trim();
        }
        com.clinicbot.service.RagService.AskResult result = customerMessageService.handle(tenant, senderId, text,
                new CustomerMessageService.ReplySender() {
                    @Override
                    public String send(String reply) {
                        return sendText(pageId, token, senderId, reply);
                    }
                }, "instagram");
        if (voiceBytes != null && voiceNoteService != null) {
            voiceNoteService.attachQuestion(tenant, senderId, voiceBytes, "audio/mp4", text);
            try {
                if (result != null && result.getAnswer() != null && !result.getAnswer().trim().isEmpty())
                    voiceNoteService.botVoiceReply(tenant, senderId, result.getAnswer());
            } catch (RuntimeException ex) { log.warn("Bot voice reply failed: {}", ex.getMessage()); }
        }
    }

    private String sendText(String pageId, String token, String recipientId, String text) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("recipient", "{\"id\":\"" + recipientId + "\"}");
        form.add("message", "{\"text\":\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n") + "\"}");
        form.add("access_token", token);
        try {
            String body = restTemplate.postForEntity(GRAPH + "/me/messages", form, String.class).getBody();
            try {
                return new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(body == null ? "{}" : body).path("message_id").asText("");
            } catch (Exception ignored) {
                return "";
            }
        } catch (RuntimeException ex) {
            log.warn("Instagram DM reply failed: {}", safeMsg(ex));
            throw new IllegalStateException("Instagram send failed: " + safeMsg(ex), ex);
        }
    }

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
        lead.setChannel("instagram");
        if (!blank(name) && blank(lead.getName())) {
            lead.setName(name.length() > 128 ? name.substring(0, 128) : name);
        }
        if (blank(lead.getReferralSource())) {
            lead.setReferralSource(source);
        }
        return leads.save(lead);
    }

    static final String DM_PERMISSION_MESSAGE =
            "Instagram DMs cannot sync: the stored Facebook login never granted "
            + "instagram_manage_messages (media/posts still read fine, so IG looks "
            + "connected with 0 DM sessions). Reconnect Facebook as the Page admin "
            + "and grant instagram_manage_messages + instagram_manage_comments, "
            + "or use Connect Instagram, then Sync Instagram leads.";

    /** True only when the granted-scope list is known and lacks the DM scope. */
    static boolean missingDmPermission(String grantedScopes) {
        if (grantedScopes == null || grantedScopes.trim().isEmpty()) {
            return false;
        }
        return !("," + grantedScopes.replace(" ", "") + ",")
                .contains(",instagram_manage_messages,");
    }

    /** Permission failures get the exact re-grant instruction, not a raw code. */
    static String explainConversationError(Exception ex) {
        String msg = safeMsg(ex);
        String lower = msg.toLowerCase();
        if (lower.contains("instagram_manage_messages") || lower.contains("(#200)")
                || lower.contains("(#10)") || lower.contains("permission")) {
            return msg + " — " + DM_PERMISSION_MESSAGE;
        }
        return msg;
    }

    private CompanyChannel requireChannel(Tenant tenant) {
        CompanyChannel row = channelFor(tenant);
        if (row == null || blank(row.getAccountId())) {
            throw new IllegalStateException("Instagram is not connected for this company.");
        }
        return row;
    }

    private boolean mock() {
        return appProperties.getMockMeta().isEnabled() || appProperties.getMockSocial().isEnabled();
    }

    private static String firstPresent(String a, String b) {
        return !blank(a) ? a : b;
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
        return m.replaceAll("access_token=[^&\\s\"]+", "access_token=***");
    }
}
