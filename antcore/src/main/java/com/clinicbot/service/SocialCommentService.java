package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pulls Facebook Page comments via Graph and optionally posts AI replies
 * using the Page token stored on {@code company_channel} after Facebook Connect.
 */
@Service
public class SocialCommentService {

    private static final Logger log = LoggerFactory.getLogger(SocialCommentService.class);
    private static final String GRAPH = "https://graph.facebook.com/v21.0";
    private static final String REPLY_INSTRUCTIONS =
            "You are replying as this company's Facebook Page. Write 1-3 short, warm sentences. "
                    + "Stay on-brand from CONTEXT. Do not invent prices, discounts, or medical claims. "
                    + "If a next step helps, invite them to WhatsApp. No hashtags, no markdown.";

    private final SocialCommentRepository socialCommentRepository;
    private final SocialPostRepository socialPostRepository;
    private final CompanyChannelRepository companyChannelRepository;
    private final TenantRepository tenantRepository;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final RagService ragService;
    private final TelemetryService telemetryService;
    private final RestTemplate restTemplate;
    private OpenAiClientService openAiClientService;
    private CommentDmService commentDmService;

    /** Lazy: CommentDmService depends on this service for public replies. */
    @Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    public void setCommentDmService(CommentDmService commentDmService) {
        this.commentDmService = commentDmService;
    }

    @Autowired(required = false)
    public void setOpenAiClientService(OpenAiClientService openAiClientService) {
        this.openAiClientService = openAiClientService;
    }
    private final ObjectMapper objectMapper = new ObjectMapper();
    /** One comment pull per tenant at a time (scheduler + manual + lead sync overlap). */
    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.atomic.AtomicBoolean> syncing =
            new java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.atomic.AtomicBoolean>();
    /** Last author-backfill diagnostic per tenant, surfaced in sync/status so
     *  "Facebook user" rows always carry the exact reason, never a silent blank. */
    private final java.util.concurrent.ConcurrentHashMap<Long, Map<String, Object>> authorDiagnostics =
            new java.util.concurrent.ConcurrentHashMap<Long, Map<String, Object>>();

    public SocialCommentService(SocialCommentRepository socialCommentRepository,
                                SocialPostRepository socialPostRepository,
                                CompanyChannelRepository companyChannelRepository,
                                TenantRepository tenantRepository,
                                MetaProperties metaProperties,
                                AppProperties appProperties,
                                RagService ragService,
                                TelemetryService telemetryService,
                                RestTemplate restTemplate) {
        this.socialCommentRepository = socialCommentRepository;
        this.socialPostRepository = socialPostRepository;
        this.companyChannelRepository = companyChannelRepository;
        this.tenantRepository = tenantRepository;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.ragService = ragService;
        this.telemetryService = telemetryService;
        this.restTemplate = FacebookLeadSyncService.graphTemplate(restTemplate);
    }

    public Map<String, Object> statusFor(Tenant tenant) {
        boolean connected = facebookConnected(tenant);
        boolean enabled = tenant != null && tenant.isSocialCommentAutoReply();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("facebookConnected", Boolean.valueOf(connected));
        out.put("pendingComments", Long.valueOf(tenant == null || tenant.getId() == null ? 0L
                : socialCommentRepository.countByTenantIdAndReplyStatusAndFromPageFalse(
                        tenant.getId(), SocialCommentStatus.PENDING)));
        out.put("pendingFacebookComments", Long.valueOf(tenant == null || tenant.getId() == null ? 0L
                : socialCommentRepository.countByTenantIdAndPlatformAndReplyStatusAndFromPageFalse(
                        tenant.getId(), SocialPlatform.FACEBOOK, SocialCommentStatus.PENDING)));
        out.put("pendingInstagramComments", Long.valueOf(tenant == null || tenant.getId() == null ? 0L
                : socialCommentRepository.countByTenantIdAndPlatformAndReplyStatusAndFromPageFalse(
                        tenant.getId(), SocialPlatform.INSTAGRAM, SocialCommentStatus.PENDING)));
        out.put("autoReplyEnabled", Boolean.valueOf(enabled));
        if (tenant != null && tenant.getId() != null && authorDiagnostics.containsKey(tenant.getId())) {
            out.put("authorDiagnostic", authorDiagnostics.get(tenant.getId()));
        }
        if (!connected) {
            out.put("autoReply", "not-connected");
        } else if (enabled) {
            out.put("autoReply", "live");
        } else {
            out.put("autoReply", "off");
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listComments(Tenant tenant, int limit) {
        int size = limit <= 0 ? 50 : Math.min(limit, 200);
        List<SocialComment> rows = new ArrayList<SocialComment>(socialCommentRepository
                .findByTenantIdOrderByCommentedAtDesc(tenant.getId(), PageRequest.of(0, 200)));
        // Hide truly empty legacy rows (no author, no text): nothing to reply to.
        // Refresh backfills them from Graph by comment id, or marks them SKIPPED.
        rows.removeIf(SocialCommentService::isTrulyEmpty);
        // Business Suite order: pending/unreplied first (newest first), then
        // replied/skipped below. Own-account comments are SKIPPED, never pending.
        rows.sort((a, b) -> {
            int ra = pendingRank(a);
            int rb = pendingRank(b);
            if (ra != rb) {
                return Integer.compare(ra, rb);
            }
            Instant ta = a.getCommentedAt() == null ? Instant.EPOCH : a.getCommentedAt();
            Instant tb = b.getCommentedAt() == null ? Instant.EPOCH : b.getCommentedAt();
            return tb.compareTo(ta);
        });
        if (rows.size() > size) {
            rows = rows.subList(0, size);
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < rows.size(); i++) {
            out.add(toMap(rows.get(i)));
        }
        return out;
    }

    /** One infinite-scroll page of comments (default 20), pending first, optional platform. */
    @Transactional(readOnly = true)
    public Map<String, Object> commentsPage(Tenant tenant, int page, int size, String platform) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? 20 : Math.min(size, 50);
        SocialPlatform filter = null;
        if (platform != null && !platform.trim().isEmpty()
                && !"All".equalsIgnoreCase(platform.trim())) {
            try {
                filter = SocialPlatform.valueOf(platform.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unknown comment platform: " + platform);
            }
        }
        org.springframework.data.domain.Page<SocialComment> result = socialCommentRepository
                .pageForTenant(tenant.getId(), filter, PageRequest.of(safePage, safeSize));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (SocialComment row : result.getContent()) {
            rows.add(toMap(row));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("comments", rows);
        out.put("page", Integer.valueOf(safePage));
        out.put("size", Integer.valueOf(safeSize));
        out.put("total", Long.valueOf(result.getTotalElements()));
        out.put("hasMore", Boolean.valueOf(result.hasNext()));
        return out;
    }

    /**
     * One post's comments + replies already sent, for the Social Publisher
     * post pop-out. Matched by the post's external id + platform so comments
     * beyond the first comments page still show. A post that was never
     * published externally (no external id) honestly has no comments yet.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> commentsForPost(Tenant tenant, Long postId) {
        SocialPost post = socialPostRepository.findById(postId)
                .filter(p -> tenant != null && tenant.getId() != null
                        && tenant.getId().equals(p.getTenantId()))
                .orElseThrow(() -> new IllegalArgumentException("Post not found."));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        long pending = 0L;
        if (!blank(post.getExternalPostId())) {
            List<SocialComment> found = socialCommentRepository.findForPost(
                    tenant.getId(), post.getPlatform(), post.getExternalPostId().trim(),
                    PageRequest.of(0, 200));
            java.util.Set<String> seen = new java.util.HashSet<String>();
            List<SocialComment> thread = new ArrayList<SocialComment>();
            for (SocialComment row : found) {
                if (isTrulyEmpty(row)) {
                    continue;
                }
                String key = !blank(row.getExternalCommentId())
                        ? "ext:" + row.getExternalCommentId()
                        : "id:" + row.getId();
                if (!seen.add(key)) {
                    continue;
                }
                thread.add(row);
            }
            thread.sort((a, b) -> {
                Instant ta = a.getCommentedAt();
                Instant tb = b.getCommentedAt();
                if (ta == null && tb == null) {
                    return Long.compare(a.getId() == null ? 0L : a.getId(),
                            b.getId() == null ? 0L : b.getId());
                }
                if (ta == null) {
                    return 1;
                }
                if (tb == null) {
                    return -1;
                }
                int byTime = ta.compareTo(tb);
                return byTime != 0 ? byTime
                        : Long.compare(a.getId() == null ? 0L : a.getId(),
                                b.getId() == null ? 0L : b.getId());
            });
            for (SocialComment row : thread) {
                if (!row.isFromPage()
                        && (row.getReplyStatus() == SocialCommentStatus.PENDING
                                || row.getReplyStatus() == SocialCommentStatus.FAILED)) {
                    pending++;
                }
                rows.add(toMap(row));
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("comments", rows);
        out.put("total", Integer.valueOf(rows.size()));
        out.put("pending", Long.valueOf(pending));
        return out;
    }

/**
     * Who liked/reacted to one post, for the Social Publisher post pop-out.
     * Fetched on click only (no sync load). Facebook: Graph
     * {@code /{post-id}/reactions} with the stored Page token, first 50.
     * Instagram: the IG Graph API exposes only {@code like_count} for media,
     * never the liker list, so this returns an honest unavailable state
     * instead of a fake or empty list. No scraping.
     */
    public Map<String, Object> likersForPost(Tenant tenant, Long postId) {
        SocialPost post = socialPostRepository.findById(postId)
                .filter(p -> tenant != null && tenant.getId() != null
                        && tenant.getId().equals(p.getTenantId()))
                .orElseThrow(() -> new IllegalArgumentException("Post not found."));
        String platform = post.getPlatform() == null ? "" : post.getPlatform().name();
        if (post.getPlatform() == SocialPlatform.INSTAGRAM) {
            return likersUnavailable(platform, post, "instagram-api-no-likers",
                    "Instagram doesn't share who liked a post via its API — only the like count. "
                            + "Open the post in Instagram to see likers there.");
        }
        if (post.getPlatform() != SocialPlatform.FACEBOOK) {
            return likersUnavailable(platform, post, "unsupported-platform",
                    "Liker list is only available for Facebook posts.");
        }
        if (blank(post.getExternalPostId())) {
            return likersUnavailable(platform, post, "not-published",
                    "This post has not been published to Facebook yet, so there are no likers to show.");
        }
        if (appProperties.getMockSocial().isEnabled() || appProperties.getMockMeta().isEnabled()) {
            return likersUnavailable(platform, post, "mock-mode",
                    "Mock mode is on, so real Facebook likers are not fetched.");
        }
        PageCreds creds;
        try {
            creds = requirePage(tenant);
        } catch (IllegalStateException ex) {
            return likersUnavailable(platform, post, "facebook-not-connected", ex.getMessage());
        }
        try {
            JsonNode root = fetchReactions(post.getExternalPostId().trim(), creds.token, true);
            List<Map<String, Object>> likers = likerRows(root.path("data"));
            long total = root.path("summary").has("total_count")
                    ? root.path("summary").path("total_count").asLong()
                    : (post.getLikeCount() == null ? likers.size() : post.getLikeCount().longValue());
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("available", Boolean.TRUE);
            out.put("platform", platform);
            out.put("likers", likers);
            out.put("total", Long.valueOf(total));
            out.put("hasMore", Boolean.valueOf(total > likers.size()
                    || !blank(root.path("paging").path("next").asText(""))));
            out.put("likeCount", post.getLikeCount());
            return out;
        } catch (Exception ex) {
            String detail = graphErrorDetail(ex);
            log.warn("fb-post-likers tenant={} post={} failed: {}",
                    tenant.getCode(), postId, clip(detail, 200));
            return likersUnavailable(platform, post, "graph-error",
                    "Facebook did not return the liker list. Meta said: " + detail);
        }
    }

    private JsonNode fetchReactions(String externalPostId, String token, boolean withPic) throws Exception {
        URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + externalPostId + "/reactions")
                .queryParam("fields", withPic ? "id,name,type,pic" : "id,name,type")
                .queryParam("limit", "50")
                .queryParam("summary", "true")
                .queryParam("access_token", token)
                .build().encode().toUri();
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            return objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
        } catch (Exception ex) {
            // Older Graph versions reject the pic field on reactions; retry without it.
            if (withPic && graphErrorDetail(ex).toLowerCase().contains("pic")) {
                return fetchReactions(externalPostId, token, false);
            }
            throw ex;
        }
    }

    /** Reaction nodes -> deduped liker rows (id, name, type, avatar, profile link if given). */
    static List<Map<String, Object>> likerRows(JsonNode data) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (data == null || !data.isArray()) {
            return rows;
        }
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (int i = 0; i < data.size(); i++) {
            JsonNode node = data.get(i);
            String id = text(node, "id");
            String name = text(node, "name");
            String key = !blank(id) ? "id:" + id : "name:" + name;
            if ((blank(id) && blank(name)) || !seen.add(key)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", blank(id) ? null : id);
            row.put("name", blank(name) ? "Facebook user" : name);
            String type = text(node, "type");
            row.put("type", blank(type) ? "LIKE" : type);
            String pic = text(node, "pic");
            if (blank(pic)) {
                pic = node.path("picture").path("data").path("url").asText("");
            }
            row.put("avatarUrl", blank(pic) ? null : pic.trim());
            String link = text(node, "link");
            row.put("profileUrl", blank(link) ? null : link);
            rows.add(row);
        }
        return rows;
    }

    private static Map<String, Object> likersUnavailable(String platform, SocialPost post,
                                                         String reason, String message) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("available", Boolean.FALSE);
        out.put("platform", platform);
        out.put("reason", reason);
        out.put("message", message);
        out.put("likers", new ArrayList<Map<String, Object>>());
        out.put("total", Long.valueOf(post.getLikeCount() == null ? 0L : post.getLikeCount().longValue()));
        out.put("hasMore", Boolean.FALSE);
        out.put("likeCount", post.getLikeCount());
        return out;
    }

    /** Meta error message/code from a Graph failure, token stripped. */
    private String graphErrorDetail(Exception ex) {
        String body = null;
        if (ex instanceof org.springframework.web.client.HttpStatusCodeException) {
            body = ((org.springframework.web.client.HttpStatusCodeException) ex).getResponseBodyAsString();
        }
        if (!blank(body)) {
            try {
                JsonNode err = objectMapper.readTree(body).path("error");
                String message = text(err, "message");
                if (!blank(message)) {
                    long code = err.path("code").asLong(0L);
                    return sanitizeMetaError(code > 0L ? message + " (code " + code + ")" : message);
                }
            } catch (Exception ignored) {
                // fall through to exception message
            }
        }
        String detail = sanitizeMetaError(ex.getMessage());
        return blank(detail) ? "unknown error" : detail;
    }

    @Transactional
    public Map<String, Object> setAutoReply(Tenant tenant, boolean enabled) {
        if (enabled && !facebookConnected(tenant)) {
            throw new IllegalStateException("Connect Facebook Page before turning on AI auto-reply.");
        }
        tenant.setSocialCommentAutoReply(enabled);
        tenantRepository.save(tenant);
        return statusFor(tenant);
    }

    // NOT @Transactional: the Graph feed call must not hold a DB connection /
    // row locks (dashboard 504s). Each comment upsert commits on its own.
    public Map<String, Object> syncComments(Tenant tenant) {
        java.util.concurrent.atomic.AtomicBoolean flag = tenant == null || tenant.getId() == null
                ? new java.util.concurrent.atomic.AtomicBoolean(false)
                : syncing.computeIfAbsent(tenant.getId(),
                        k -> new java.util.concurrent.atomic.AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("synced", Integer.valueOf(0));
            out.put("skipped", "already-running");
            out.put("comments", commentsPage(tenant, 0, 20, null).get("comments"));
            out.putAll(statusFor(tenant));
            return out;
        }
        long started = System.currentTimeMillis();
        try {
            PageCreds creds = requirePage(tenant);
            int upserted = pullFeedComments(tenant, creds);
            log.info("fb-comment-sync tenant={} upserted={} ms={}",
                    tenant.getCode(), upserted, System.currentTimeMillis() - started);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("synced", Integer.valueOf(upserted));
            Map<String, Object> firstComments = commentsPage(tenant, 0, 20, null);
            out.put("comments", firstComments.get("comments"));
            out.put("commentsTotal", firstComments.get("total"));
            out.put("commentsHasMore", firstComments.get("hasMore"));
            org.springframework.data.domain.Page<com.clinicbot.domain.SocialPost> firstPosts =
                    socialPostRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId(),
                            PageRequest.of(0, 20));
            out.put("posts", firstPosts.getContent());
            out.put("postsTotal", Long.valueOf(firstPosts.getTotalElements()));
            out.put("postsHasMore", Boolean.valueOf(firstPosts.hasNext()));
            out.putAll(statusFor(tenant));
            return out;
        } finally {
            flag.set(false);
        }
    }

    /**
     * Not one long transaction. The model call and the Graph post must not share a
     * transaction that a failed log write has already marked rollback-only.
     */
    public Map<String, Object> replyToComment(Tenant tenant, Long commentId, String overrideText) {
        SocialComment comment = socialCommentRepository.findByIdAndTenantId(commentId, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Comment not found."));
        if (comment.isFromPage()) {
            throw new IllegalStateException("This comment is from the Page itself.");
        }
        String answer = overrideText == null || overrideText.trim().isEmpty()
                ? generateReply(tenant, comment)
                : overrideText.trim();
        postReply(tenant, comment, answer);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("comment", toMap(comment));
        return out;
    }

    /**
     * Every 30 seconds: pull Page comments for every Facebook-connected company.
     * AI replies run only when that company turned on auto-reply.
     */
    @Scheduled(fixedDelay = 60000L, initialDelay = 30000L)
    public void syncAndAutoReplyDue() {
        List<CompanyChannel> channels = companyChannelRepository.findByPlatform("facebook");
        for (int i = 0; i < channels.size(); i++) {
            CompanyChannel channel = channels.get(i);
            if (channel == null || channel.getTenantId() == null || !channel.hasLogin()) {
                continue;
            }
            Tenant tenant = tenantRepository.findById(channel.getTenantId()).orElse(null);
            if (tenant == null || !tenant.isActive() || tenant.isRemoved()) {
                continue;
            }
            try {
                syncComments(tenant);
                // Keyword automation first: a matched comment gets its DM +
                // template reply and is marked REPLIED, so AI auto-reply
                // never double-replies to it.
                if (commentDmService != null) {
                    commentDmService.runPending(tenant, 25);
                }
                if (tenant.isSocialCommentAutoReply()) {
                    autoReplyPending(tenant, 10);
                }
            } catch (RuntimeException ex) {
                log.warn("Social comment sync/auto-reply failed for {}: {}",
                        tenant.getCode(), ex.getMessage());
            }
        }
    }

    public int autoReplyPending(Tenant tenant, int limit) {
        int size = limit <= 0 ? 10 : Math.min(limit, 25);
        List<SocialComment> pending = socialCommentRepository
                .findByTenantIdAndReplyStatusOrderByCommentedAtAsc(
                        tenant.getId(), SocialCommentStatus.PENDING, PageRequest.of(0, size));
        int replied = 0;
        for (int i = 0; i < pending.size(); i++) {
            SocialComment comment = pending.get(i);
            if (comment.isFromPage()) {
                comment.setReplyStatus(SocialCommentStatus.SKIPPED);
                socialCommentRepository.save(comment);
                continue;
            }
            try {
                String answer = generateReply(tenant, comment);
                postReply(tenant, comment, answer);
                replied++;
            } catch (RuntimeException ex) {
                log.warn("Auto-reply failed comment {}: {}", comment.getExternalCommentId(), ex.getMessage());
                comment.setReplyStatus(SocialCommentStatus.FAILED);
                comment.setErrorMessage(clip(ex.getMessage(), 512));
                socialCommentRepository.save(comment);
            }
        }
        return replied;
    }

    private String generateReply(Tenant tenant, SocialComment comment) {
        String question = comment.getMessage() == null || comment.getMessage().trim().isEmpty()
                ? "Thanks for commenting!"
                : comment.getMessage().trim();
        String seen = describeAttachment(comment);
        if (!blank(seen)) {
            question = question + "\n[The commenter sent an image/sticker. Vision description: "
                    + clip(seen, 500) + "] Reply to what the image shows, warmly and briefly.";
        }
        // draft() does not persist chat and throws when the LLM call failed (e.g. retired Claude model → 404),
        // so we never post "Claude chat failed: HTTP 404." onto the Page as a reply.
        RagService.AskResult result = ragService.draft(tenant, question, REPLY_INSTRUCTIONS, null);
        String answer = result == null ? null : result.getAnswer();
        if (answer == null || answer.trim().isEmpty()) {
            throw new IllegalStateException("AI did not return a reply.");
        }
        return answer.trim();
    }

    /** Post a fixed template reply (Comment-to-DM public reply). Throws on failure. */
    public void postTemplateReply(Tenant tenant, SocialComment comment, String answer) {
        postReply(tenant, comment, answer);
    }

    private void postReply(Tenant tenant, SocialComment comment, String answer) {
        boolean instagram = comment.getPlatform() == SocialPlatform.INSTAGRAM;
        PageCreds creds = instagram ? requireInstagram(tenant) : requirePage(tenant);
        String resource = comment.getExternalCommentId();
        String detail = "{\"preview\":\"" + clip(TelemetryService.preview(answer, 160), 200)
                .replace("\"", "'") + "\"}";
        if (appProperties.getMockSocial().isEnabled() || appProperties.getMockMeta().isEnabled()) {
            comment.setReplyText(answer);
            comment.setReplyExternalId("mock-reply-" + comment.getId());
            comment.setReplyStatus(SocialCommentStatus.REPLIED);
            comment.setRepliedAt(Instant.now());
            comment.setErrorMessage(null);
            socialCommentRepository.save(comment);
            log.info("[MOCK SOCIAL] Page comment reply on {}: {}", comment.getExternalCommentId(), answer);
            telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.commentReply",
                    resource, detail + ",\"mock\":true", tenant.getId(), tenant.getCode(), 200);
            return;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("message", answer);
        form.add("access_token", creds.token);
        // IG comment replies go to /{ig-comment-id}/replies; FB to /{comment-id}/comments.
        String url = GRAPH + "/" + comment.getExternalCommentId() + (instagram ? "/replies" : "/comments");
        try {
            ResponseEntity<String> resp = restTemplate.postForEntity(url, form, String.class);
            String replyId = objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("id").asText("");
            comment.setReplyText(answer);
            comment.setReplyExternalId(blank(replyId) ? null : replyId);
            comment.setReplyStatus(SocialCommentStatus.REPLIED);
            comment.setRepliedAt(Instant.now());
            comment.setErrorMessage(null);
            socialCommentRepository.save(comment);
            telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.commentReply",
                    resource, detail, tenant.getId(), tenant.getCode(), 200);
        } catch (Exception ex) {
            comment.setReplyStatus(SocialCommentStatus.FAILED);
            comment.setErrorMessage(clip(ex.getMessage(), 512));
            socialCommentRepository.save(comment);
            String err = clip(ex.getMessage(), 200);
            if (err == null) {
                err = "failed";
            }
            telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.commentReply",
                    resource, "{\"error\":\"" + err.replace("\"", "'") + "\"}",
                    tenant.getId(), tenant.getCode(), 500);
            throw new IllegalStateException("Facebook comment reply failed: " + ex.getMessage(), ex);
        }
    }

    private int pullFeedComments(Tenant tenant, PageCreds creds) {
        if (appProperties.getMockSocial().isEnabled() || appProperties.getMockMeta().isEnabled()) {
            return 0;
        }
        // Pass URI (not String): toUriString() + getForEntity(String) double-encodes { } → %257B (Graph 2500).
        URI uri = feedCommentsUri(GRAPH, creds.pageId, creds.token);
        try {
            int count = 0;
            // Meta cursor paging: follow paging.next incrementally, bounded
            // to 5 pages x 20 posts per sync so one tenant cannot stall sync.
            for (int page = 0; page < 5 && uri != null; page++) {
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode root = objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
            JsonNode data = root.path("data");
            if (!data.isArray() || data.size() == 0) {
                break;
            }
            for (int i = 0; i < data.size(); i++) {
                JsonNode post = data.get(i);
                String postId = text(post, "id");
                upsertFeedPost(tenant, post);
                JsonNode comments = post.path("comments").path("data");
                if (!comments.isArray()) {
                    continue;
                }
                for (int c = 0; c < comments.size(); c++) {
                    if (upsertComment(tenant, creds.pageId, postId, comments.get(c))) {
                        count++;
                    }
                }
            }
            String next = root.path("paging").path("next").asText("");
            uri = next == null || next.trim().isEmpty() ? null : URI.create(next);
            }
            count += backfillBlankComments(tenant, creds);
            return count;
        } catch (Exception ex) {
            throw new IllegalStateException("Facebook comment sync failed: " + ex.getMessage(), ex);
        }
    }

    /**
     * Single-encode Graph nested fields. RestTemplate must receive this {@link URI}, not a String,
     * or braces become %257B and Meta returns OAuthException 2500.
     */
    static URI feedCommentsUri(String graphBase, String pageId, String accessToken) {
        return UriComponentsBuilder.fromHttpUrl(graphBase + "/" + pageId + "/feed")
                .queryParam("fields",
                        "id,message,story,status_type,created_time,permalink_url,full_picture,picture,"
                                + "attachments{type,url,media{image{src}},subattachments{data{type,media{image{src}}}}},"
                                + "reactions.summary(true).limit(0),comments.summary(true).limit(40){id,from{id,name,picture{url}},message,created_time,"
                                + "attachment{type,title,url,media{image{src}}},"
                                + "comments.limit(5){id,from{id,name,picture{url}},message,created_time}}")
                .queryParam("limit", "20")
                .queryParam("access_token", accessToken)
                .build()
                .encode()
                .toUri();
    }

    /** Upsert one Graph comment node. Returns true when a new PENDING row was created. */
    boolean upsertComment(Tenant tenant, String pageId, String postId, JsonNode node) {
        String commentId = text(node, "id");
        if (blank(commentId)) {
            return false;
        }
        SocialComment existing = socialCommentRepository.findByExternalCommentId(commentId).orElse(null);
        String authorId = text(node.path("from"), "id");
        String authorName = text(node.path("from"), "name");
        String authorAvatarUrl = authorAvatarUrl(node.path("from"));
        String message = text(node, "message");
        if (blank(message)) {
            // Attachment/sticker/photo-only comments have no text in Graph.
            message = attachmentLabel(node.path("attachment"));
        }
        String attachmentUrl = attachmentImageUrl(node.path("attachment"));
        String attachmentType = text(node.path("attachment"), "type");
        boolean fromPage = !blank(pageId) && pageId.equals(authorId);
        // Already answered on the Page itself? Nested replies from the Page
        // mean this comment is not pending (Business Suite to-do parity).
        String pageReply = null;
        JsonNode replies = node.path("comments").path("data");
        if (replies.isArray()) {
            for (int i = 0; i < replies.size(); i++) {
                if (!blank(pageId) && pageId.equals(text(replies.get(i).path("from"), "id"))) {
                    pageReply = text(replies.get(i), "message");
                }
            }
        }
        if (blank(authorId) && blank(authorName) && blank(message) && blank(attachmentUrl)) {
            // Truly empty (Graph omitted author+text, e.g. deleted/hidden):
            // never create a blank pending row; retire a legacy blank row.
            if (existing != null && existing.getReplyStatus() == SocialCommentStatus.PENDING
                    && isTrulyEmpty(existing)) {
                existing.setReplyStatus(SocialCommentStatus.SKIPPED);
                existing.setSyncedAt(Instant.now());
                socialCommentRepository.save(existing);
            }
            return false;
        }
        if (existing != null) {
            // Merge, never overwrite stored author/text with Graph blanks:
            // refresh backfills legacy blank rows instead of wiping good data.
            if (!blank(message)) {
                existing.setMessage(message);
            }
            if (!blank(attachmentUrl)) {
                existing.setAttachmentUrl(attachmentUrl);
            }
            if (!blank(attachmentType)) {
                existing.setAttachmentType(clip(attachmentType, 64));
            }
            if (!blank(authorId)) {
                existing.setAuthorId(authorId);
            }
            if (!blank(authorName)) {
                existing.setAuthorName(authorName);
            }
            if (!blank(authorAvatarUrl)) {
                existing.setAuthorAvatarUrl(authorAvatarUrl);
            }
            if (!blank(authorId)) {
                existing.setFromPage(fromPage);
            }
            if (!blank(postId)) {
                existing.setExternalPostId(postId);
            }
            if (!blank(text(node, "created_time"))) {
                existing.setCommentedAt(parseTime(text(node, "created_time")));
            }
            existing.setSyncedAt(Instant.now());
            if (existing.isFromPage() && existing.getReplyStatus() == SocialCommentStatus.PENDING) {
                existing.setReplyStatus(SocialCommentStatus.SKIPPED);
            }
            if (!existing.isFromPage() && pageReply != null
                    && existing.getReplyStatus() == SocialCommentStatus.PENDING) {
                existing.setReplyStatus(SocialCommentStatus.REPLIED);
                if (blank(existing.getReplyText())) {
                    existing.setReplyText(pageReply);
                }
            }
            socialCommentRepository.save(existing);
            return false;
        }
        SocialComment row = new SocialComment();
        row.setTenantId(tenant.getId());
        row.setPlatform(SocialPlatform.FACEBOOK);
        row.setExternalPostId(postId);
        row.setExternalCommentId(commentId);
        row.setAuthorId(blank(authorId) ? null : authorId);
        row.setAuthorName(blank(authorName) ? null : authorName);
        row.setAuthorAvatarUrl(blank(authorAvatarUrl) ? null : authorAvatarUrl);
        row.setMessage(blank(message) ? null : message);
        row.setAttachmentUrl(blank(attachmentUrl) ? null : attachmentUrl);
        row.setAttachmentType(blank(attachmentType) ? null : clip(attachmentType, 64));
        row.setFromPage(fromPage);
        row.setCommentedAt(parseTime(text(node, "created_time")));
        row.setSyncedAt(Instant.now());
        row.setReplyStatus(fromPage ? SocialCommentStatus.SKIPPED
                : pageReply != null ? SocialCommentStatus.REPLIED : SocialCommentStatus.PENDING);
        if (!fromPage && pageReply != null) {
            row.setReplyText(pageReply);
        }
        socialCommentRepository.save(row);
        return !fromPage && pageReply == null;
    }

    /**
     * Legacy blank rows (author/text empty, often on posts older than the
     * 20-post feed window) are refetched directly by comment id on refresh.
     * Bounded; a comment Graph still returns empty/deleted becomes SKIPPED
     * via {@link #upsertComment} instead of pending forever.
     */
    /** Legacy blank rows, plus sticker/photo label rows stored before image src was fetched. */
    static boolean needsBackfill(SocialComment row) {
        if (blank(row.getAuthorName()) || blank(row.getMessage())) {
            return true;
        }
        String m = row.getMessage().trim();
        return blank(row.getAttachmentUrl())
                && (m.startsWith("[Sticker]") || m.startsWith("[Photo attachment]")
                        || m.startsWith("[GIF attachment]") || m.startsWith("[Attachment]"));
    }

    int backfillBlankComments(Tenant tenant, PageCreds creds) {
        List<SocialComment> rows = socialCommentRepository
                .findByTenantIdOrderByCommentedAtDesc(tenant.getId(), PageRequest.of(0, 200));
        int fetched = 0;
        int attempted = 0;
        int resolved = 0;
        int stillAnonymous = 0;
        String lastError = null;
        for (int i = 0; i < rows.size() && fetched < 20; i++) {
            SocialComment row = rows.get(i);
            if (row.getPlatform() != SocialPlatform.FACEBOOK || row.isFromPage()
                    || row.getReplyStatus() != SocialCommentStatus.PENDING
                    || !needsBackfill(row)) {
                continue;
            }
            fetched++;
            boolean wasAnonymous = blank(row.getAuthorName());
            if (wasAnonymous) {
                attempted++;
            }
            try {
                // Route 1: single comment, Page token.
                lastError = fetchCommentNode(tenant, creds, row, creds.token, lastError);
                SocialComment refreshed = reload(row);
                // Route 2: post /comments edge (paged, stream), Page token.
                if (blank(refreshed.getAuthorName())) {
                    lastError = fetchAuthorFromPostComments(tenant, creds, refreshed, creds.token, lastError);
                    refreshed = reload(row);
                }
                // Route 3: same two routes with the Page-admin user token.
                // Graph sometimes returns `from` to the admin who granted
                // pages_read_user_content when the Page token gets it omitted.
                if (blank(refreshed.getAuthorName()) && !blank(creds.userToken)
                        && !creds.userToken.equals(creds.token)) {
                    lastError = fetchCommentNode(tenant, creds, refreshed, creds.userToken, lastError);
                    refreshed = reload(row);
                    if (blank(refreshed.getAuthorName())) {
                        lastError = fetchAuthorFromPostComments(tenant, creds, refreshed,
                                creds.userToken, lastError);
                        refreshed = reload(row);
                    }
                }
                // Route 4: author profile lookup, both tokens.
                if (blank(refreshed.getAuthorName()) && !blank(refreshed.getAuthorId())) {
                    lastError = fetchAuthorProfile(creds, refreshed, creds.token, lastError);
                    if (blank(refreshed.getAuthorName()) && !blank(creds.userToken)
                            && !creds.userToken.equals(creds.token)) {
                        lastError = fetchAuthorProfile(creds, refreshed, creds.userToken, lastError);
                    }
                }
                if (wasAnonymous && !blank(refreshed.getAuthorName())) {
                    resolved++;
                } else if (blank(refreshed.getAuthorName())) {
                    stillAnonymous++;
                    log.warn("fb-comment-author tenant={} comment={} author omitted by Graph on all routes",
                            tenant.getCode(), row.getExternalCommentId());
                }
            } catch (Exception ex) {
                lastError = sanitizeMetaError(ex.getMessage());
                if (wasAnonymous) {
                    stillAnonymous++;
                }
                log.warn("fb-comment-backfill tenant={} comment={} failed: {}",
                        tenant.getCode(), row.getExternalCommentId(), clip(lastError, 200));
                if (isTrulyEmpty(row)) {
                    row.setReplyStatus(SocialCommentStatus.SKIPPED);
                    row.setSyncedAt(Instant.now());
                    socialCommentRepository.save(row);
                }
            }
        }
        recordAuthorDiagnostic(tenant, creds, attempted, resolved, stillAnonymous, lastError);
        return fetched;
    }

    private SocialComment reload(SocialComment row) {
        return socialCommentRepository.findByExternalCommentId(row.getExternalCommentId()).orElse(row);
    }

    /**
     * Store the diagnostic the portal shows next to "Facebook user" rows.
     * When names are still missing and granted scopes were never recorded,
     * ask Meta live (/me/permissions with the admin token) so the reason
     * names the real blocker instead of guessing.
     */
    private void recordAuthorDiagnostic(Tenant tenant, PageCreds creds, int attempted, int resolved,
                                        int stillAnonymous, String lastError) {
        if (tenant == null || tenant.getId() == null) {
            return;
        }
        String permissionState = authorPermissionState(creds.grantedScopes);
        if (stillAnonymous > 0 && "not-checked".equals(permissionState) && !blank(creds.userToken)) {
            String live = liveGrantedScopes(creds.userToken);
            if (live != null) {
                permissionState = authorPermissionState(live);
                CompanyChannel channel = companyChannelRepository
                        .findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
                if (channel != null) {
                    channel.setGrantedScopes(live);
                    companyChannelRepository.save(channel);
                }
            }
        }
        Map<String, Object> diag = new LinkedHashMap<String, Object>();
        diag.put("attempted", Integer.valueOf(attempted));
        diag.put("resolved", Integer.valueOf(resolved));
        diag.put("stillAnonymous", Integer.valueOf(stillAnonymous));
        diag.put("pagesReadUserContent", permissionState);
        diag.put("lastError", lastError);
        diag.put("reason", authorDiagnosticReason(permissionState, stillAnonymous, lastError));
        diag.put("checkedAt", Instant.now().toString());
        authorDiagnostics.put(tenant.getId(), diag);
        if (stillAnonymous > 0) {
            log.warn("fb-comment-author-diagnostic tenant={} attempted={} resolved={} stillAnonymous={} "
                            + "pages_read_user_content={} lastError={}",
                    tenant.getCode(), attempted, resolved, stillAnonymous, permissionState, lastError);
        }
    }

    /** Permissions Meta actually granted this admin token; null when the check itself fails. */
    private String liveGrantedScopes(String userToken) {
        try {
            URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/me/permissions")
                    .queryParam("access_token", userToken)
                    .build().encode().toUri();
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode data = objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody()).path("data");
            if (!data.isArray()) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < data.size(); i++) {
                if ("granted".equals(text(data.get(i), "status"))) {
                    if (sb.length() > 0) {
                        sb.append(',');
                    }
                    sb.append(text(data.get(i), "permission"));
                }
            }
            return sb.toString();
        } catch (Exception ex) {
            log.warn("fb-comment-author me/permissions check failed: {}",
                    clip(sanitizeMetaError(ex.getMessage()), 200));
            return null;
        }
    }

    /** Single-comment fetch with one token; returns updated lastError. */
    private String fetchCommentNode(Tenant tenant, PageCreds creds, SocialComment row, String token,
                                    String lastError) {
        try {
            URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + row.getExternalCommentId())
                    .queryParam("fields", "id,from{id,name,picture{url}},message,created_time,attachment{type,title,url,media{image{src}}}")
                    .queryParam("access_token", token)
                    .build().encode().toUri();
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode node = objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
            upsertComment(tenant, creds.pageId, row.getExternalPostId(), node);
            return lastError;
        } catch (Exception ex) {
            return sanitizeMetaError(ex.getMessage());
        }
    }

    /**
     * Direct /{post-id}/comments edge, filter=stream, following paging cursors
     * (a sticker comment deep in a busy post is not on page one).
     */
    private String fetchAuthorFromPostComments(Tenant tenant, PageCreds creds, SocialComment row,
                                               String token, String lastError) {
        if (blank(row.getExternalPostId())) {
            return lastError;
        }
        try {
            String next = null;
            for (int page = 0; page < 5; page++) {
                URI uri;
                if (next == null) {
                    uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + row.getExternalPostId() + "/comments")
                            .queryParam("fields", "id,from{id,name,picture{url}},message,created_time,attachment{type,title,url,media{image{src}}}")
                            .queryParam("filter", "stream")
                            .queryParam("limit", "100")
                            .queryParam("access_token", token)
                            .build().encode().toUri();
                } else {
                    uri = URI.create(next);
                }
                ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
                JsonNode root = objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
                JsonNode data = root.path("data");
                if (!data.isArray()) {
                    return lastError;
                }
                for (int i = 0; i < data.size(); i++) {
                    if (row.getExternalCommentId().equals(text(data.get(i), "id"))) {
                        upsertComment(tenant, creds.pageId, row.getExternalPostId(), data.get(i));
                        return lastError;
                    }
                }
                next = text(root.path("paging"), "next");
                if (blank(next)) {
                    return lastError;
                }
            }
            return lastError;
        } catch (Exception ex) {
            String err = sanitizeMetaError(ex.getMessage());
            log.warn("fb-comment-author-edge tenant={} comment={} failed: {}",
                    tenant.getCode(), row.getExternalCommentId(), clip(err, 200));
            return err;
        }
    }

    /** Last resort: /{author-id}?fields=name,picture{url}. */
    private String fetchAuthorProfile(PageCreds creds, SocialComment row, String token, String lastError) {
        try {
            URI uri = UriComponentsBuilder.fromHttpUrl(GRAPH + "/" + row.getAuthorId())
                    .queryParam("fields", "name,picture{url}")
                    .queryParam("access_token", token)
                    .build().encode().toUri();
            ResponseEntity<String> resp = restTemplate.getForEntity(uri, String.class);
            JsonNode node = objectMapper.readTree(resp.getBody() == null ? "{}" : resp.getBody());
            applyAuthorProfile(row, node);
            socialCommentRepository.save(row);
            return lastError;
        } catch (Exception ex) {
            String err = sanitizeMetaError(ex.getMessage());
            log.warn("fb-comment-author-profile comment={} failed: {}",
                    row.getExternalCommentId(), clip(err, 200));
            return err;
        }
    }

    static void applyAuthorProfile(SocialComment row, JsonNode profile) {
        String name = text(profile, "name");
        if (!blank(name)) {
            row.setAuthorName(name);
        }
        String avatar = authorAvatarUrl(profile);
        if (!blank(avatar)) {
            row.setAuthorAvatarUrl(avatar);
        }
    }

    /** from.picture.data.url (nested) or picture.url depending on field expansion. */
    static String authorAvatarUrl(JsonNode from) {
        if (from == null || from.isMissingNode() || from.isNull()) {
            return "";
        }
        String url = text(from.path("picture").path("data"), "url");
        if (blank(url)) {
            url = text(from.path("picture"), "url");
        }
        return !blank(url) && url.length() <= 2048 && url.startsWith("http") ? url : "";
    }

    static boolean isTrulyEmpty(SocialComment row) {
        return row != null && blank(row.getAuthorId()) && blank(row.getAuthorName())
                && blank(row.getMessage()) && blank(row.getAttachmentUrl());
    }

    /** Label for attachment-only comments so the row is never blank. */
    static String attachmentLabel(JsonNode attachment) {
        if (attachment == null || attachment.isMissingNode() || attachment.isNull()) {
            return "";
        }
        String type = text(attachment, "type").toLowerCase(java.util.Locale.ROOT);
        String title = text(attachment, "title");
        String label;
        if (type.contains("photo") || type.contains("image")) {
            label = "[Photo attachment]";
        } else if (type.contains("video")) {
            label = "[Video attachment]";
        } else if (type.contains("sticker")) {
            label = "[Sticker]";
        } else if (type.contains("gif") || type.contains("animated")) {
            label = "[GIF attachment]";
        } else if (!blank(type) || !blank(title) || !blank(text(attachment, "url"))) {
            label = "[Attachment]";
        } else {
            return "";
        }
        return blank(title) ? label : label + " " + clip(title, 120);
    }



    /** Best post image: attachment media first, then full_picture/picture. Never truncated. */
    static String bestPostImageUrl(JsonNode post) {
        java.util.List<String> candidates = new java.util.ArrayList<String>();
        JsonNode atts = post.path("attachments").path("data");
        if (atts.isArray()) {
            for (JsonNode att : atts) {
                candidates.add(text(att.path("media").path("image"), "src"));
                JsonNode subs = att.path("subattachments").path("data");
                if (subs.isArray()) {
                    for (JsonNode sub : subs) {
                        candidates.add(text(sub.path("media").path("image"), "src"));
                    }
                }
            }
        }
        candidates.add(text(post, "full_picture"));
        candidates.add(text(post, "picture"));
        for (String c : candidates) {
            if (!blank(c) && c.length() <= 2048 && c.startsWith("http")) {
                return c;
            }
        }
        return "";
    }

    /** Sticker/photo comment image src. attachment.url is a FB page link, not an image. */
    static String attachmentImageUrl(JsonNode attachment) {
        if (attachment == null || attachment.isMissingNode() || attachment.isNull()) {
            return "";
        }
        String src = text(attachment.path("media").path("image"), "src");
        if (blank(src)) {
            JsonNode subs = attachment.path("subattachments").path("data");
            if (subs.isArray()) {
                for (JsonNode sub : subs) {
                    src = text(sub.path("media").path("image"), "src");
                    if (!blank(src)) break;
                }
            }
        }
        return !blank(src) && src.length() <= 2048 && src.startsWith("http") ? src : "";
    }

    /** Vision description of a sticker/photo comment, best-effort. */
    private String describeAttachment(SocialComment comment) {
        if (openAiClientService == null || comment == null || blank(comment.getAttachmentUrl())) {
            return "";
        }
        try {
            URI uri = URI.create(comment.getAttachmentUrl());
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !(host.endsWith(".fbcdn.net") || host.endsWith(".cdninstagram.com")
                            || host.contains("scontent"))) {
                return "";
            }
            ResponseEntity<byte[]> resp = restTemplate.getForEntity(uri, byte[].class);
            byte[] bytes = resp.getBody();
            if (bytes == null || bytes.length == 0 || bytes.length > 5 * 1024 * 1024) {
                return "";
            }
            String mime = resp.getHeaders().getContentType() == null ? "image/png"
                    : resp.getHeaders().getContentType().toString().split(";")[0].trim();
            if (!mime.startsWith("image/")) {
                mime = "image/png";
            }
            return openAiClientService.describeImage(bytes, mime);
        } catch (Exception ex) {
            log.warn("comment attachment vision skipped: {}", ex.getClass().getSimpleName());
            return "";
        }
    }

    static int pendingRank(SocialComment row) {
        if (row == null || row.isFromPage()) {
            return 2;
        }
        SocialCommentStatus st = row.getReplyStatus();
        return st == SocialCommentStatus.PENDING || st == SocialCommentStatus.FAILED ? 0 : 1;
    }

    /** Upsert one real Page feed post (dedupe tenant+external id; merges auto-post rows). */
    boolean upsertFeedPost(Tenant tenant, JsonNode post) {
        String postId = text(post, "id");
        if (blank(postId) || socialPostRepository == null) {
            return false;
        }
        SocialPost row = socialPostRepository.findByTenantIdAndExternalPostId(tenant.getId(), postId)
                .orElse(null);
        boolean created = row == null;
        if (created) {
            row = new SocialPost();
            row.setTenantId(tenant.getId());
            row.setPlatform(SocialPlatform.FACEBOOK);
            row.setExternalPostId(postId);
        }
        String caption = text(post, "message");
        if (blank(caption)) {
            caption = text(post, "story");
        }
        if (!blank(caption)) {
            row.setCaption(caption);
        } else if (created) {
            row.setCaption("(no caption)");
        }
        String picture = bestPostImageUrl(post);
        if (!blank(picture)) {
            row.setMediaUrl(picture);
        }
        String permalink = text(post, "permalink_url");
        if (!blank(permalink) && permalink.length() <= 2048) {
            row.setPermalink(permalink);
        }
        Instant when = parseTime(text(post, "created_time"));
        row.setPostedAt(when);
        if (row.getScheduledAt() == null) {
            row.setScheduledAt(when);
        }
        row.setStatus(SocialPostStatus.POSTED);
        if (created || blank(row.getSource()) || "antcore".equals(row.getSource())) {
            row.setSource(created ? "facebook-feed" : row.getSource());
        }
        String mediaType = text(post, "status_type");
        JsonNode attachments = post.path("attachments").path("data");
        if (attachments.isArray() && attachments.size() > 0) {
            String attachmentType = text(attachments.get(0), "type");
            if (!blank(attachmentType)) mediaType = attachmentType;
        }
        if (!blank(mediaType)) {
            row.setMediaType(mediaType.length() > 32 ? mediaType.substring(0, 32) : mediaType);
        }
        JsonNode summary = post.path("comments").path("summary");
        if (summary.has("total_count")) {
            row.setCommentCount(Integer.valueOf(summary.path("total_count").asInt()));
        }
        JsonNode reactions = post.path("reactions").path("summary");
        if (reactions.has("total_count")) {
            row.setLikeCount(Integer.valueOf(reactions.path("total_count").asInt()));
        }
        socialPostRepository.save(row);
        return created;
    }

    private boolean facebookConnected(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return false;
        }
        try {
            requirePage(tenant);
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private PageCreds requireInstagram(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            throw new IllegalStateException("Company is required.");
        }
        CompanyChannel channel = companyChannelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
        String igId = channel == null ? null : channel.getAccountId();
        String token = firstPresent(channel == null ? null : channel.getPageAccessToken(),
                channel == null ? null : channel.getAccessToken(), null);
        if (blank(igId) || blank(token)) {
            throw new IllegalStateException("Instagram is not connected for this company.");
        }
        return new PageCreds(igId.trim(), token.trim());
    }

    private PageCreds requirePage(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            throw new IllegalStateException("Company is required.");
        }
        CompanyChannel channel = companyChannelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
        String pageId = firstPresent(channel == null ? null : channel.getPageId(),
                channel == null ? null : channel.getAccountId(),
                metaProperties.getGraph().getPageId());
        String token = firstPresent(channel == null ? null : channel.getPageAccessToken(),
                channel == null ? null : channel.getAccessToken(),
                metaProperties.getGraph().getPageAccessToken());
        if (blank(pageId) || blank(token)) {
            throw new IllegalStateException(
                    "Facebook Page is not connected for this company (need page id + page access token on company_channel).");
        }
        if (!blank(pageId) && pageId.startsWith("act_")) {
            throw new IllegalStateException("Facebook Page id is missing (ad account id is not a Page).");
        }
        return new PageCreds(pageId.trim(), token.trim(),
                channel == null ? null : channel.getAccessToken(),
                channel == null ? null : channel.getGrantedScopes());
    }

    static Map<String, Object> toMap(SocialComment row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", row.getId());
        m.put("platform", row.getPlatform() == null ? null : row.getPlatform().name());
        m.put("externalPostId", row.getExternalPostId());
        m.put("externalCommentId", row.getExternalCommentId());
        m.put("authorId", row.getAuthorId());
        m.put("authorName", blank(row.getAuthorName())
                ? (row.getPlatform() == SocialPlatform.INSTAGRAM ? "Instagram user" : "Facebook user")
                : row.getAuthorName());
        m.put("authorAvatarUrl", row.getAuthorAvatarUrl());
        m.put("message", row.getMessage());
        m.put("attachmentUrl", row.getAttachmentUrl());
        m.put("attachmentType", row.getAttachmentType());
        m.put("fromPage", Boolean.valueOf(row.isFromPage()));
        m.put("replyStatus", row.getReplyStatus() == null ? null : row.getReplyStatus().name());
        m.put("replyText", row.getReplyText());
        m.put("replyExternalId", row.getReplyExternalId());
        m.put("repliedAt", row.getRepliedAt() == null ? null : row.getRepliedAt().toString());
        m.put("errorMessage", row.getErrorMessage());
        m.put("commentedAt", row.getCommentedAt() == null ? null : row.getCommentedAt().toString());
        m.put("syncedAt", row.getSyncedAt() == null ? null : row.getSyncedAt().toString());
        return m;
    }

    private static Instant parseTime(String raw) {
        if (blank(raw)) {
            return Instant.now();
        }
        try {
            String normalized = raw.trim();
            // Graph often returns +0000; OffsetDateTime wants +00:00
            if (normalized.matches(".*[+-]\\d{4}$")) {
                int n = normalized.length();
                normalized = normalized.substring(0, n - 2) + ":" + normalized.substring(n - 2);
            }
            return java.time.OffsetDateTime.parse(normalized).toInstant();
        } catch (DateTimeParseException ex) {
            try {
                return Instant.parse(raw.replace("+0000", "Z"));
            } catch (RuntimeException ignored) {
                return Instant.now();
            }
        }
    }

    private static String firstPresent(String... values) {
        if (values == null) {
            return null;
        }
        for (int i = 0; i < values.length; i++) {
            if (!blank(values[i])) {
                return values[i].trim();
            }
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        String value = node.path(field).asText("");
        return value == null ? "" : value.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty() || "changeme".equalsIgnoreCase(value.trim());
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static final class PageCreds {
        private final String pageId;
        private final String token;
        /** Page-admin user token (may differ from Page token); author routes try both. */
        private final String userToken;
        /** Granted scopes recorded at connect; null = never checked. */
        private final String grantedScopes;

        private PageCreds(String pageId, String token) {
            this(pageId, token, null, null);
        }

        private PageCreds(String pageId, String token, String userToken, String grantedScopes) {
            this.pageId = pageId;
            this.token = token;
            this.userToken = userToken;
            this.grantedScopes = grantedScopes;
        }
    }

    /** granted / not-granted / not-checked for pages_read_user_content. */
    static String authorPermissionState(String grantedScopes) {
        if (grantedScopes == null || grantedScopes.trim().isEmpty()) {
            return "not-checked";
        }
        return ("," + grantedScopes.replace(" ", "") + ",").contains(",pages_read_user_content,")
                ? "granted" : "not-granted";
    }

    /**
     * Exact, honest reason author names are missing. Only blame the permission
     * when the granted-scope list proves it; when granted and Graph still omits
     * {@code from}, that is Meta's Standard Access limit for public commenters
     * and reconnecting will not fix it — Advanced Access will.
     */
    static String authorDiagnosticReason(String permissionState, int stillAnonymous, String lastError) {
        if (stillAnonymous <= 0) {
            return null;
        }
        if ("not-granted".equals(permissionState)) {
            return stillAnonymous + " comment author name(s) hidden: pages_read_user_content was not "
                    + "granted on the Facebook connection. Reconnect Facebook as the Page admin "
                    + "(Darryl for Nuvo Clinic) and grant pages_read_user_content, then Refresh.";
        }
        if ("granted".equals(permissionState)) {
            return stillAnonymous + " comment author name(s) hidden: pages_read_user_content is granted, "
                    + "but Meta omitted the author (from) on every route (comment, post comments edge, "
                    + "profile lookup; Page token and Page-admin token). This is Meta Standard Access: "
                    + "public commenters who have no role on the antcoreAI app stay anonymous until "
                    + "pages_read_user_content gets Advanced Access in App Review. Reconnecting will not fix it.";
        }
        String base = stillAnonymous + " comment author name(s) hidden: Meta omitted the author (from) "
                + "and the granted permissions were never checked. Reconnect Facebook as the Page admin "
                + "(Darryl for Nuvo Clinic) granting pages_read_user_content, then Refresh.";
        return blank(lastError) ? base : base + " Last Meta error: " + lastError;
    }

    /** Strip any access_token that leaked into an exception message/URL. */
    static String sanitizeMetaError(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.replaceAll("access" + "_token=[^& ]+", "access" + "_token=***");
        return clip(clean.trim(), 300);
    }
}
