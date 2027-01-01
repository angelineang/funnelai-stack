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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    static final int MAX_CONVERSATIONS = 100;
    static final int MAX_CONVERSATION_PAGES = 10;
    // Meta only returns details for the 20 most recent messages.
    static final int MAX_MESSAGES_PER_CONVERSATION = 20;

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
        // Tri-state so diagnostics never guess: unknown = scopes never stored.
        out.put("instagramDmPermission", row == null ? "not-connected"
                : row.getGrantedScopes() == null || row.getGrantedScopes().trim().isEmpty() ? "unknown"
                : dmMissing ? "missing" : "granted");
        out.put("instagramLastSyncNote", row == null ? null : row.getLastSyncNote());
        String syncError = null;
        Map<String, Object> job = null;
        if (tenant != null && tenant.getId() != null) {
            job = jobs.get(tenant.getId());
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
        // Structured counts for plain owner-facing UI. The raw note stays
        // available for collapsed technical details/support.
        out.put("instagramLastSync", lastSyncSummary(
                row == null ? null : row.getLastSyncNote(), job,
                out.get("instagramLastSyncedAt") == null ? null
                        : String.valueOf(out.get("instagramLastSyncedAt"))));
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
                    // ConcurrentHashMap rejects null values; sync result
                    // legitimately contains nulls (e.g. no connection note).
                    // putAll here threw a bare NullPointerException and the
                    // whole sync reported failed (Nuvo 2026-12-30 23:58).
                    putAllNonNull(job, sync(fresh));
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

    /** Synchronous body; phases isolated, partial counts + diagnostics returned. */
    public Map<String, Object> sync(Tenant tenant) {
        CompanyChannel row = requireChannel(tenant);
        String igId = row.getAccountId();
        String pageId = row.getPageId();
        String token = firstPresent(row.getPageAccessToken(), row.getAccessToken());
        List<String> errors = new ArrayList<String>();
        int[] commentResult = new int[]{0, 0};
        Map<String, Object> convResult = new LinkedHashMap<String, Object>();
        convResult.put("conversationsFetched", Integer.valueOf(0));
        convResult.put("conversations", Integer.valueOf(0));
        convResult.put("messagesImported", Integer.valueOf(0));
        convResult.put("conversationsSkipped", Integer.valueOf(0));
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
                Object convErrors = convResult.get("errors");
                if (convErrors instanceof List) {
                    for (Object e : (List<?>) convErrors) {
                        errors.add("conversations: " + String.valueOf(e));
                    }
                }
            } catch (RuntimeException ex) {
                errors.add("conversations: " + explainConversationError(ex));
                log.warn("Instagram conversation sync failed for {}: {}", tenant.getCode(), safeMsg(ex));
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("commentsSeen", Integer.valueOf(commentResult[0]));
        out.put("commentLeads", Integer.valueOf(commentResult[1]));
        out.putAll(convResult);
        out.remove("errors");
        if (!errors.isEmpty()) {
            out.put("partial", Boolean.TRUE);
            out.put("errors", errors);
        }
        // Persist the outcome: the in-memory job dies on restart/deploy, and
        // a silent "synced" with 0 DMs (Nuvo 2026-12-30) must stay visible
        // in Chatbot/Dashboard until a sync actually imports conversations.
        String note = syncNote(convResult, errors);
        out.put("instagramSyncNote", note);
        try {
            row.setLastSyncNote(note);
            row.setSyncedAt(Instant.now());
            channels.save(row);
        } catch (RuntimeException ex) {
            log.warn("Instagram sync note not saved tenant {}: {}", tenant.getCode(), safeMsg(ex));
        }
        out.putAll(statusFor(tenant));
        // statusFor reads the previous job; keep this run's note authoritative.
        out.put("instagramSyncNote", note);
        out.put("instagramLastSyncNote", note);
        return out;
    }

    static String syncNote(Map<String, Object> conv, List<String> errors) {
        int fetched = intOf(conv.get("conversationsFetched"));
        int imported = intOf(conv.get("conversations"));
        int messages = intOf(conv.get("messagesImported"));
        int skipped = intOf(conv.get("conversationsSkipped"));
        int pages = intOf(conv.get("conversationPagesFollowed"));
        int variants = intOf(conv.get("conversationVariantsTried"));
        int msgsFetched = intOf(conv.get("messagesFetched"));
        int leadOnly = intOf(conv.get("leadOnlyConversations"));
        StringBuilder note = new StringBuilder("Instagram DM sync ")
                .append(Instant.now().toString())
                .append(": Meta returned ").append(fetched)
                .append(" conversation(s), imported ").append(imported)
                .append(" conversation(s) / ").append(messages).append(" message(s)");
        if (pages > 0 || variants > 0) {
            note.append(" [").append(variants).append(" list variant(s), ")
                    .append(pages).append(" page(s) followed, ")
                    .append(msgsFetched).append(" message(s) fetched");
            int empty = intOf(conv.get("messagesSkippedEmpty"));
            int dedupe = intOf(conv.get("messagesSkippedDedupe"));
            int identical = intOf(conv.get("messagesSkippedIdenticalReply"));
            if (empty + dedupe + identical > 0) {
                note.append(", skipped empty=").append(empty)
                        .append(" already-imported=").append(dedupe)
                        .append(" identical-reply=").append(identical);
            }
            note.append("]");
        }
        if (skipped > 0) {
            note.append(", skipped ").append(skipped)
                    .append(" conversation(s) (no customer participant or no readable messages)");
        }
        if (leadOnly > 0) {
            note.append(", ").append(leadOnly)
                    .append(" lead(s) created with no readable messages — no Chatbot session "
                            + "appears until Meta returns message details for them");
        }
        note.append(".");
        if (fetched <= 1 && (errors == null || errors.isEmpty())) {
            // Nuvo 2026-12-31: Business Suite showed Melvis Ho + 3 more DMs
            // but Meta returned exactly 1 conversation / 0 messages. All
            // list variants (Page + IG edge, folders, paging) are now tried,
            // so a still-tiny result is Meta-side filtering, named honestly:
            // Standard Access only exposes conversations with people who
            // have a role on the app until Advanced Access is approved, and
            // the IG app's Connected-tools message access must be allowed.
            note.append(" Meta returned ").append(fetched == 0 ? "no" : "only 1")
                    .append(" Instagram conversation(s) across Page/IG edges and folders. "
                    + "If Business Suite shows more DMs, Meta may be filtering them: "
                    + "instagram_manage_messages may not be granted to this login, Advanced "
                    + "Access may not be approved yet (Standard Access only exposes "
                    + "conversations with people who have a role on the app), message access "
                    + "may be off in the Instagram app (Settings > Messages and story replies "
                    + "> Message controls > Connected tools: Allow access to messages), or the "
                    + "DMs belong to a different Page/IG link. Reconnect Facebook as the Page "
                    + "admin granting instagram_manage_messages, then Sync Instagram leads again.");
        }
        if (errors != null && !errors.isEmpty()) {
            note.append(" Errors: ").append(errors.get(0));
        }
        return note.toString();
    }

    /**
     * Counts from the persisted raw sync note, overlaid with the in-memory
     * job when present. This is presentation data only; sync behaviour and
     * the raw diagnostic note are unchanged.
     */
    static Map<String, Object> lastSyncSummary(String note, Map<String, Object> job,
                                               String syncedAt) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (syncedAt != null && !syncedAt.trim().isEmpty()) {
            out.put("syncedAt", syncedAt);
        }
        if (note != null) {
            Matcher time = Pattern.compile("Instagram DM sync (\\S+):").matcher(note);
            if (!out.containsKey("syncedAt") && time.find()) {
                out.put("syncedAt", time.group(1).trim());
            }
            putParsed(out, "conversationsFetched", note,
                    "Meta returned (\\d+) conversation\\(s\\)", 1);
            putParsed(out, "conversationsImported", note,
                    "imported (\\d+) conversation\\(s\\) / (\\d+) message\\(s\\)", 1);
            putParsed(out, "messagesImported", note,
                    "imported (\\d+) conversation\\(s\\) / (\\d+) message\\(s\\)", 2);
            putParsed(out, "conversationVariantsTried", note,
                    "\\[(\\d+) list variant\\(s\\), (\\d+) page\\(s\\) followed, (\\d+) message\\(s\\) fetched", 1);
            putParsed(out, "conversationPagesFollowed", note,
                    "\\[(\\d+) list variant\\(s\\), (\\d+) page\\(s\\) followed, (\\d+) message\\(s\\) fetched", 2);
            putParsed(out, "messagesFetched", note,
                    "\\[(\\d+) list variant\\(s\\), (\\d+) page\\(s\\) followed, (\\d+) message\\(s\\) fetched", 3);
            putParsed(out, "messagesSkippedEmpty", note,
                    "skipped empty=(\\d+) already-imported=(\\d+) identical-reply=(\\d+)", 1);
            putParsed(out, "messagesSkippedDedupe", note,
                    "skipped empty=(\\d+) already-imported=(\\d+) identical-reply=(\\d+)", 2);
            putParsed(out, "messagesSkippedIdenticalReply", note,
                    "skipped empty=(\\d+) already-imported=(\\d+) identical-reply=(\\d+)", 3);
            putParsed(out, "conversationsSkipped", note,
                    ", skipped (\\d+) conversation\\(s\\)", 1);
            putParsed(out, "leadOnlyConversations", note,
                    ", (\\d+) lead\\(s\\) created with no readable messages", 1);
        }
        if (job != null) {
            copyJobCount(out, job, "conversationsFetched", "conversationsFetched");
            copyJobCount(out, job, "conversationsImported", "conversations");
            copyJobCount(out, job, "messagesImported", "messagesImported");
            copyJobCount(out, job, "conversationsSkipped", "conversationsSkipped");
            copyJobCount(out, job, "messagesFetched", "messagesFetched");
            copyJobCount(out, job, "messagesSkippedEmpty", "messagesSkippedEmpty");
            copyJobCount(out, job, "messagesSkippedDedupe", "messagesSkippedDedupe");
            copyJobCount(out, job, "messagesSkippedIdenticalReply", "messagesSkippedIdenticalReply");
            copyJobCount(out, job, "leadOnlyConversations", "leadOnlyConversations");
            copyJobCount(out, job, "messagesFailed", "messagesFailed");
            copyJobCount(out, job, "conversationVariantsTried", "conversationVariantsTried");
            copyJobCount(out, job, "conversationPagesFollowed", "conversationPagesFollowed");
            copyJobCount(out, job, "commentsSeen", "commentsSeen");
            copyJobCount(out, job, "commentLeads", "commentLeads");
            Object finishedAt = job.get("finishedAt");
            if (finishedAt != null && !String.valueOf(finishedAt).trim().isEmpty()) {
                out.put("syncedAt", String.valueOf(finishedAt));
            }
        }
        return out;
    }

    private static void putParsed(Map<String, Object> out, String key, String note,
                                  String regex, int group) {
        Matcher matcher = Pattern.compile(regex).matcher(note);
        if (matcher.find()) {
            out.put(key, Integer.valueOf(matcher.group(group)));
        }
    }

    private static void copyJobCount(Map<String, Object> out, Map<String, Object> job,
                                     String key, String jobKey) {
        Object value = job.get(jobKey);
        if (value instanceof Number) {
            out.put(key, Integer.valueOf(((Number) value).intValue()));
        }
    }

    private static int intOf(Object v) {
        return v instanceof Number ? ((Number) v).intValue() : 0;
    }

    /** Returns {commentsSeen, newCommentLeads}. Media covers posts/reels/videos. */
    int[] syncMediaComments(Tenant tenant, CompanyChannel row, String igId, String token) {
        if (mock()) {
            return new int[]{0, 0};
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + igId + "/media")
                .queryParam("fields", "id,caption,timestamp,permalink,media_url,thumbnail_url,media_type,media_product_type,"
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
        String mediaType = text(media, "media_product_type");
        if (blank(mediaType)) mediaType = text(media, "media_type");
        if (!blank(mediaType)) row.setMediaType(mediaType.length() > 32 ? mediaType.substring(0, 32) : mediaType);
        if (media.has("comments_count")) {
            row.setCommentCount(Integer.valueOf(media.path("comments_count").asInt()));
        }
        if (media.has("like_count") && !media.path("like_count").isNull()) {
            row.setLikeCount(Integer.valueOf(media.path("like_count").asInt()));
        }
        socialPosts.save(row);
        return created;
    }

    /**
     * Two-step Meta-documented flow: list conversations, then read each
     * conversation's messages edge. The previous single nested expansion
     * (participants + messages.limit{...} on the list call) is the Messenger
     * shape; on platform=instagram it can error or return empty, and the
     * partial error was swallowed by the Dashboard as a silent "synced"
     * (Nuvo 2026-12-30: 1 comment lead, 0 DM sessions, no error shown).
     * Returns diagnostics: fetched / imported / messages / skipped / errors.
     */
    Map<String, Object> syncConversations(Tenant tenant, String igId, String pageId, String token) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<String> errors = new ArrayList<String>();
        if (mock()) {
            out.put("conversationsFetched", Integer.valueOf(0));
            out.put("conversations", Integer.valueOf(0));
            out.put("messagesImported", Integer.valueOf(0));
            out.put("conversationsSkipped", Integer.valueOf(0));
            out.put("errors", errors);
            return out;
        }
        java.util.LinkedHashMap<String, JsonNode> byId =
                new java.util.LinkedHashMap<String, JsonNode>();
        // Try every list shape Meta exposes and merge deduped. Nuvo
        // 2026-12-31: Page edge returned exactly 1 conversation while
        // Business Suite showed 4+ DMs, and the old code only tried the
        // IG-account edge when the Page returned 0 — so it never ran.
        // Folders: IG threads live in primary/general/requests; the
        // folder parameter is undocumented for IG, so failures of folder
        // variants are diagnostic only, never fatal.
        String[][] variants = new String[][]{
                {pageId, null}, {igId, null},
                {pageId, "general"}, {igId, "general"},
                {pageId, "requests"}, {igId, "requests"},
                {pageId, "inbox"}, {igId, "inbox"}};
        int variantsTried = 0;
        int variantErrors = 0;
        int pagesFollowed = 0;
        int pageFetched = 0;
        String firstListError = null;
        java.util.Set<String> seenVariants = new java.util.HashSet<String>();
        for (String[] variant : variants) {
            String ownerId = variant[0];
            String folder = variant[1];
            if (blank(ownerId) || byId.size() >= MAX_CONVERSATIONS) {
                continue;
            }
            if (!seenVariants.add(ownerId + "|" + folder)) {
                continue;
            }
            variantsTried++;
            int[] diag = new int[]{0};
            try {
                throttleConversationsApi();
                List<JsonNode> convs = listConversations(ownerId, folder, token, diag);
                pagesFollowed += diag[0];
                if (folder == null && ownerId.equals(pageId)) {
                    pageFetched = convs.size();
                }
                for (JsonNode conv : convs) {
                    String id = text(conv, "id");
                    if (!id.isEmpty() && !byId.containsKey(id)
                            && byId.size() < MAX_CONVERSATIONS) {
                        byId.put(id, conv);
                    }
                }
            } catch (RuntimeException ex) {
                variantErrors++;
                if (firstListError == null) {
                    firstListError = explainConversationError(ex);
                }
                log.warn("Instagram conversations variant owner={} folder={} failed tenant {}: {}",
                        ownerId.equals(pageId) ? "page" : "ig", folder,
                        tenant.getCode(), safeMsg(ex));
            }
        }
        if (byId.isEmpty() && firstListError != null) {
            errors.add(firstListError);
        }
        int importedConvs = 0;
        int messages = 0;
        int skipped = 0;
        int msgsFetched = 0;
        int skipEmpty = 0;
        int skipDedupe = 0;
        int skipIdentical = 0;
        int leadOnly = 0;
        int msgsFailed = 0;
        for (JsonNode conv : byId.values()) {
            String convId = text(conv, "id");
            Instant updated = FacebookLeadSyncService.parseTime(text(conv, "updated_time"));
            JsonNode msgs;
            try {
                throttleConversationsApi();
                msgs = fetchMessages(convId, token);
                if (msgs == null || msgs.size() == 0) {
                    // Messages edge empty: nested messages on the
                    // conversation node is the other documented shape.
                    JsonNode nested = conv.path("messages").path("data");
                    if (nested.isArray() && nested.size() > 0) {
                        msgs = nested;
                    }
                }
            } catch (RuntimeException ex) {
                skipped++;
                if (errors.isEmpty()) {
                    errors.add(explainConversationError(ex));
                }
                log.warn("Instagram conversation {} messages failed tenant {}: {}",
                        convId, tenant.getCode(), safeMsg(ex));
                continue;
            }
            int[] r;
            try {
                r = importConversationMessages(tenant, igId, pageId, updated, msgs, errors);
            } catch (RuntimeException ex) {
                // One malformed conversation must not abort the rest.
                skipped++;
                if (errors.isEmpty()) {
                    errors.add(explainConversationError(ex));
                }
                log.warn("Instagram conversation {} import failed tenant {}: {}",
                        convId, tenant.getCode(), safeMsg(ex));
                continue;
            }
            // r = {convImported, messagesImported, messagesFetched,
            //      skippedEmpty, skippedDedupe, skippedIdentical, leadOnly}
            if (r[0] == 0) {
                skipped++;
            } else {
                importedConvs += r[0];
            }
            messages += r[1];
            msgsFetched += r[2];
            skipEmpty += r[3];
            skipDedupe += r[4];
            skipIdentical += r[5];
            leadOnly += r[6];
            if (r.length > 7) {
                msgsFailed += r[7];
            }
        }
        out.put("conversationsFetched", Integer.valueOf(byId.size()));
        out.put("conversationsFetchedFromPage", Integer.valueOf(pageFetched));
        out.put("conversations", Integer.valueOf(importedConvs));
        out.put("messagesImported", Integer.valueOf(messages));
        out.put("conversationsSkipped", Integer.valueOf(skipped));
        out.put("conversationPagesFollowed", Integer.valueOf(pagesFollowed));
        out.put("conversationVariantsTried", Integer.valueOf(variantsTried));
        out.put("conversationVariantErrors", Integer.valueOf(variantErrors));
        out.put("messagesFetched", Integer.valueOf(msgsFetched));
        out.put("messagesSkippedEmpty", Integer.valueOf(skipEmpty));
        out.put("messagesSkippedDedupe", Integer.valueOf(skipDedupe));
        out.put("messagesSkippedIdenticalReply", Integer.valueOf(skipIdentical));
        out.put("leadOnlyConversations", Integer.valueOf(leadOnly));
        out.put("messagesFailed", Integer.valueOf(msgsFailed));
        out.put("errors", errors);
        log.info("ig-dm-sync tenant={} fetched={} pageFetched={} variants={}/{} pages={} "
                        + "imported={} messages={}/{} skipped={} leadOnly={} errors={}",
                tenant.getCode(), byId.size(), pageFetched, variantsTried, variantErrors,
                pagesFollowed, importedConvs, messages, msgsFetched, skipped, leadOnly,
                errors.size());
        return out;
    }

    /** Meta allows 2 Conversations API calls/sec per IG professional account. */
    private void throttleConversationsApi() {
        try {
            Thread.sleep(550L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * One list variant, following paging.next (cursor) until the cap.
     * diag[0] receives pages followed. Participants included so customer
     * identity survives an empty messages edge; if Meta rejects the
     * participants field, retry once with minimal fields.
     */
    private List<JsonNode> listConversations(String ownerId, String folder, String token, int[] diag) {
        List<JsonNode> all = new ArrayList<JsonNode>();
        String fields = "id,updated_time,participants";
        URI uri = conversationsUri(ownerId, folder, fields, token);
        for (int page = 0; page < MAX_CONVERSATION_PAGES && uri != null
                && all.size() < MAX_CONVERSATIONS; page++) {
            JsonNode root;
            try {
                ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
                root = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
            } catch (Exception ex) {
                if (page == 0 && fields.contains("participants")) {
                    fields = "id,updated_time";
                    uri = conversationsUri(ownerId, folder, fields, token);
                    continue;
                }
                throw new IllegalStateException("Instagram conversation sync failed: " + safeMsg(ex), ex);
            }
            JsonNode data = root.path("data");
            if (data.isArray()) {
                for (JsonNode conv : data) {
                    all.add(conv);
                }
            }
            String next = text(root.path("paging"), "next");
            // paging.next embeds the access token; only follow Meta Graph.
            uri = next.startsWith(GRAPH + "/") ? URI.create(next) : null;
            if (uri != null) {
                diag[0]++;
                throttleConversationsApi();
            }
        }
        return all;
    }

    private URI conversationsUri(String ownerId, String folder, String fields, String token) {
        UriComponentsBuilder b = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + ownerId + "/conversations")
                .queryParam("platform", "instagram")
                .queryParam("fields", fields)
                .queryParam("limit", String.valueOf(MAX_CONVERSATIONS));
        if (!blank(folder)) {
            b.queryParam("folder", folder);
        }
        return b.queryParam("access_token", token).build().encode().toUri();
    }

    /**
     * Messages edge first; if it returns nothing (Nuvo 2026-12-31: the one
     * returned conversation imported 0 messages), fall back to the nested
     * messages field on the conversation node, then per-message detail
     * calls for ids that arrived without body/from (documented IG flow:
     * GET /{conversation}?fields=messages, then GET /{message-id}).
     */
    private JsonNode fetchMessages(String conversationId, String token) {
        JsonNode data = graphData(GRAPH + "/" + conversationId + "/messages", token,
                "Instagram messages fetch failed");
        if (data.size() == 0) {
            try {
                throttleConversationsApi();
                URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + conversationId)
                        .queryParam("fields", "messages.limit(" + MAX_MESSAGES_PER_CONVERSATION
                                + "){id,created_time,from,to,message,attachments}")
                        .queryParam("access_token", token)
                        .build().encode().toUri();
                ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
                JsonNode nested = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody())
                        .path("messages").path("data");
                if (nested.isArray() && nested.size() > 0) {
                    data = nested;
                }
            } catch (Exception ex) {
                log.warn("Instagram conversation {} nested messages fallback failed: {}",
                        conversationId, safeMsg(ex));
            }
        }
        // Enrich id-only / body-less messages with per-message detail.
        com.fasterxml.jackson.databind.node.ArrayNode enriched = mapper.createArrayNode();
        for (JsonNode m : data) {
            String mid = text(m, "id");
            boolean needsDetail = !mid.isEmpty()
                    && (messageBody(m).isEmpty() || text(m.path("from"), "id").isEmpty());
            if (needsDetail) {
                try {
                    throttleConversationsApi();
                    URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + mid)
                            .queryParam("fields", "id,created_time,from,to,message,attachments")
                            .queryParam("access_token", token)
                            .build().encode().toUri();
                    ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
                    JsonNode detail = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
                    if (!text(detail, "id").isEmpty()) {
                        enriched.add(detail);
                        continue;
                    }
                } catch (Exception ex) {
                    log.warn("Instagram message {} detail fetch failed: {}", mid, safeMsg(ex));
                }
            }
            enriched.add(m);
        }
        return enriched;
    }

    private JsonNode graphData(String url, String token, String errorPrefix) {
        URI uri = UriComponentsBuilder.fromHttpUrl(url)
                .queryParam("fields", "id,created_time,from,to,message,attachments")
                .queryParam("limit", String.valueOf(MAX_MESSAGES_PER_CONVERSATION))
                .queryParam("access_token", token)
                .build().encode().toUri();
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode data = mapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
            return data.isArray() ? data : mapper.createArrayNode();
        } catch (Exception ex) {
            throw new IllegalStateException(errorPrefix + ": " + safeMsg(ex), ex);
        }
    }

    /**
     * Customer identity from message from/to (participants expansion is not
     * needed): the side that is neither the IG account nor the Page.
     * Package-visible for tests. Returns {conversationsImported, messagesImported}.
     */
    int[] importConversationMessages(Tenant tenant, String igId, String pageId,
                                     Instant updated, JsonNode msgs) {
        return importConversationMessages(tenant, igId, pageId, updated, msgs,
                new ArrayList<String>());
    }

    int[] importConversationMessages(Tenant tenant, String igId, String pageId,
                                     Instant updated, JsonNode msgs,
                                     List<String> errors) {
        String igsid = "";
        String name = "";
        if (msgs != null && msgs.isArray()) {
            for (JsonNode m : msgs) {
                String[] from = customerSide(m.path("from"), igId, pageId);
                if (from != null) {
                    igsid = from[0];
                    name = from[1];
                    break;
                }
                JsonNode to = m.path("to");
                JsonNode toData = to.path("data");
                if (toData.isArray()) {
                    for (JsonNode side : toData) {
                        String[] hit = customerSide(side, igId, pageId);
                        if (hit != null) {
                            igsid = hit[0];
                            name = hit[1];
                            break;
                        }
                    }
                } else {
                    String[] hit = customerSide(to, igId, pageId);
                    if (hit != null) {
                        igsid = hit[0];
                        name = hit[1];
                    }
                }
                if (!igsid.isEmpty()) {
                    break;
                }
            }
        }
        if (igsid.isEmpty()) {
            int fetched = msgs != null && msgs.isArray() ? msgs.size() : 0;
            return new int[]{0, 0, fetched, fetched, 0, 0, 0};
        }
        return importMessages(tenant, igId, pageId, igsid, name, updated, msgs, errors);
    }

    private static String[] customerSide(JsonNode side, String igId, String pageId) {
        if (side == null || side.isMissingNode() || side.isNull()) {
            return null;
        }
        String id = text(side, "id");
        if (id.isEmpty() || id.equals(igId) || id.equals(pageId)) {
            return null;
        }
        String name = text(side, "name");
        if (name.isEmpty()) {
            String username = text(side, "username");
            name = username.isEmpty() ? "" : "@" + username.replace("@", "");
        }
        return new String[]{id, name};
    }

    /** Package-visible for tests (nested participants/messages shape). */
    int[] importConversation(Tenant tenant, String igId, String pageId, JsonNode conv) {
        String igsid = "";
        String name = "";
        for (JsonNode p : conv.path("participants").path("data")) {
            String[] hit = customerSide(p, igId, pageId);
            if (hit != null) {
                igsid = hit[0];
                name = hit[1];
                break;
            }
        }
        Instant updated = FacebookLeadSyncService.parseTime(text(conv, "updated_time"));
        JsonNode msgs = conv.path("messages").path("data");
        if (igsid.isEmpty()) {
            return importConversationMessages(tenant, igId, pageId, updated, msgs);
        }
        return importMessages(tenant, igId, pageId, igsid, name, updated, msgs,
                new ArrayList<String>());
    }

    /**
     * Returns {convImported, messagesImported, messagesFetched,
     * skippedEmpty, skippedDedupe, skippedIdenticalReply, leadOnly}.
     * convImported is 1 only when at least one message is in ChatLog
     * (newly imported or already there): a lead created with zero readable
     * messages has no Chatbot session and must not count as success
     * (Nuvo 2026-12-31: "imported 1 / 0 message(s)", session invisible).
     */
    private int[] importMessages(Tenant tenant, String igId, String pageId, String igsid,
                                 String name, Instant updated, JsonNode msgs,
                                 List<String> errors) {
        // A lead-save failure must not lose the messages themselves: the
        // session is keyed by waUser, and the lead is retried below.
        Lead lead = null;
        int failed = 0;
        try {
            lead = upsertLead(tenant, igsid, name, "Instagram DM", updated);
        } catch (RuntimeException ex) {
            failed++;
            addImportError(errors, ex);
            log.warn("Instagram DM lead upsert failed tenant {}: {}",
                    tenant.getCode(), safeMsg(ex));
        }
        int imported = 0;
        int fetched = 0;
        int skipEmpty = 0;
        int skipDedupe = 0;
        int skipIdentical = 0;
        if (msgs != null && msgs.isArray()) {
            fetched = msgs.size();
            for (int i = msgs.size() - 1; i >= 0; i--) {
                JsonNode m = msgs.get(i);
                String mid = text(m, "id");
                String body = messageBody(m);
                String fromId = text(m.path("from"), "id");
                if (mid.isEmpty() || body.isEmpty()) {
                    skipEmpty++;
                    continue;
                }
                // One bad row (e.g. an over-long Meta message id hitting a
                // varchar limit) must not abort the rest of the conversation
                // or lose its counts (Nuvo tester DM, 2027-01-01).
                try {
                    String storedMid = storedExternalId(mid);
                    if (chatLogs.existsByTenantIdAndExternalId(tenant.getId(), storedMid)
                            || chatLogs.existsByTenantIdAndOutboundExternalId(tenant.getId(), storedMid)) {
                        skipDedupe++;
                        continue;
                    }
                    boolean fromCustomer = !igId.equals(fromId) && !pageId.equals(fromId);
                    if (!fromCustomer) {
                        Instant at = FacebookLeadSyncService.parseTime(text(m, "created_time"));
                        Instant when = at == null ? Instant.now() : at;
                        if (chatLogs.countIdenticalAnswerInWindow(tenant.getId(), igsid,
                                java.util.Arrays.asList(body, "[staff] " + body),
                                when.minusSeconds(900), when.plusSeconds(900)) > 0) {
                            skipIdentical++;
                            continue;
                        }
                    }
                    ChatLog row = new ChatLog();
                    row.setTenantId(tenant.getId());
                    row.setWaUser(igsid);
                    row.setExternalId(storedMid);
                    row.setQuestion(fromCustomer ? body : "");
                    row.setAnswer(fromCustomer ? "" : body);
                    row.setEmotion("neutral");
                    row.setOutcome("imported");
                    Instant created = FacebookLeadSyncService.parseTime(text(m, "created_time"));
                    row.setCreatedAt(created == null ? Instant.now() : created);
                    chatLogs.save(row);
                    imported++;
                } catch (RuntimeException ex) {
                    failed++;
                    addImportError(errors, ex);
                    log.warn("Instagram DM message import failed tenant {}: {}",
                            tenant.getCode(), safeMsg(ex));
                }
            }
        }
        if (lead == null) {
            try {
                lead = upsertLead(tenant, igsid, name, "Instagram DM", updated);
            } catch (RuntimeException ex) {
                addImportError(errors, ex);
                log.warn("Instagram DM lead retry failed tenant {}: {}",
                        tenant.getCode(), safeMsg(ex));
            }
        }
        if (lead != null && updated != null && (lead.getLastMessageAt() == null
                || updated.isAfter(lead.getLastMessageAt()))) {
            try {
                lead.setLastMessageAt(updated);
                leads.save(lead);
            } catch (RuntimeException ex) {
                addImportError(errors, ex);
                log.warn("Instagram DM lead touch failed tenant {}: {}",
                        tenant.getCode(), safeMsg(ex));
            }
        }
        boolean sessionVisible = imported > 0 || skipDedupe > 0 || skipIdentical > 0;
        return new int[]{sessionVisible ? 1 : 0, imported, fetched,
                skipEmpty, skipDedupe, skipIdentical, sessionVisible ? 0 : 1, failed};
    }

    private static void addImportError(List<String> errors, RuntimeException ex) {
        if (errors != null && errors.isEmpty()) {
            errors.add(explainConversationError(ex));
        }
    }

    /**
     * Dedupe key stored in chat_log.external_id (varchar(512)). Meta ids are
     * opaque; an id longer than the column is stored as its SHA-256 so the
     * insert cannot fail on length and re-syncs still dedupe.
     */
    static String storedExternalId(String mid) {
        if (mid == null || mid.length() <= 512) {
            return mid;
        }
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(mid.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("sha256:");
            for (byte b : digest) {
                hex.append(String.format("%02x", Byte.valueOf(b)));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException ex) {
            return mid.substring(0, 512);
        }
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

    /** Attachment-only DMs have no message text; keep a readable placeholder. */
    static String messageBody(JsonNode m) {
        String body = text(m, "message");
        if (!body.isEmpty() || m == null) {
            return body;
        }
        JsonNode attachments = m.path("attachments");
        JsonNode list = attachments.isArray() ? attachments : attachments.path("data");
        if (list.isArray() && list.size() > 0) {
            JsonNode a = list.get(0);
            String mime = text(a, "mime_type");
            String type = text(a, "type").toLowerCase(java.util.Locale.ROOT);
            String name = text(a, "name");
            if (mime.startsWith("image/") || "image".equals(type)) {
                return "[image attachment]";
            }
            if (mime.startsWith("video/") || "video".equals(type)) {
                return "[video attachment]";
            }
            if (mime.startsWith("audio/") || "audio".equals(type)) {
                return "[audio attachment]";
            }
            if ("template".equals(type)) {
                return "[template attachment]";
            }
            if ("fallback".equals(type) || "share".equals(type)) {
                return "[shared attachment]";
            }
            if (!name.isEmpty()) {
                return "[file attachment: " + name + "]";
            }
            if (!type.isEmpty()) {
                return "[" + type + " attachment]";
            }
            return "[attachment]";
        }
        if (m.hasNonNull("sticker")) {
            return "[sticker attachment]";
        }
        if (m.hasNonNull("shares")) {
            return "[shared attachment]";
        }
        if (m.hasNonNull("attachments")) {
            return "[attachment]";
        }
        return body;
    }

    static String safeMsg(Exception ex) {
        String m = ex == null ? null : ex.getMessage();
        if (m == null || m.trim().isEmpty()) {
            // Never surface a bare exception class name to the portal.
            return "Unexpected sync error"
                    + (ex == null ? "" : " (" + ex.getClass().getSimpleName() + ")")
                    + " \u2014 please retry Sync; if it repeats, reconnect Facebook "
                    + "as the Page admin and try again.";
        }
        String out = redactToken(m);
        // Hibernate wraps the real DB cause (e.g. "value too long for type
        // character varying(128)") under a generic DataException message.
        // Technical details must name the root cause, not just the wrapper
        // (Nuvo tester DM, 2027-01-01: bare DataException, no column named).
        Throwable root = ex;
        while (root != null && root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root != null && root != ex && root.getMessage() != null
                && !root.getMessage().trim().isEmpty()
                && !out.contains(root.getMessage().trim())) {
            out = out + " [root cause: " + redactToken(root.getMessage().trim()) + "]";
        }
        return out;
    }

    private static String redactToken(String m) {
        return m.replaceAll("access_token=[^&\\s]+", "access_token=***");
    }
}
