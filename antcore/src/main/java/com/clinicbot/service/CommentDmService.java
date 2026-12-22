package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.CommentDmRule;
import com.clinicbot.domain.CommentDmRun;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CommentDmRuleRepository;
import com.clinicbot.repository.CommentDmRunRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Comment-to-DM automation (ManyChat-style keyword rules) for the Social
 * Publisher Automation tab.
 *
 * A matching Facebook/Instagram comment gets, in order: a private DM via
 * Meta's private-reply route (FB: POST /{comment-id}/private_replies,
 * IG: POST /{ig-id}/messages with recipient comment_id — a commenter's
 * author id is not a PSID, so the comment itself is the DM handle), then
 * the optional public reply template, then optional CRM lead capture using
 * the same fb-comment:/ig-comment: lead keys as the existing lead sync.
 *
 * Safeguards: one run row per comment (unique constraint = dedupe, a
 * comment never gets two automation DMs), own-account comments are skipped,
 * a per-company hourly DM rate limit, and Meta's 7-day private-reply
 * window is checked before sending so old comments fail honestly.
 */
@Service
public class CommentDmService {

    private static final Logger log = LoggerFactory.getLogger(CommentDmService.class);
    private static final String GRAPH = "https://graph.facebook.com/v21.0";
    /** Meta only allows a private reply within 7 days of the comment. */
    static final long PRIVATE_REPLY_WINDOW_SECONDS = 7L * 24L * 3600L;

    private final CommentDmRuleRepository ruleRepository;
    private final CommentDmRunRepository runRepository;
    private final SocialCommentRepository commentRepository;
    private final LeadRepository leadRepository;
    private final BookingRequestRepository bookingRepository;
    private final CompanyChannelRepository channelRepository;
    private final TenantRepository tenantRepository;
    private final SocialCommentService socialCommentService;
    private final AppProperties appProperties;
    private final MetaProperties metaProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** One automation pass per tenant at a time (scheduler + run-now overlap). */
    private final ConcurrentHashMap<Long, AtomicBoolean> running =
            new ConcurrentHashMap<Long, AtomicBoolean>();

    public CommentDmService(CommentDmRuleRepository ruleRepository,
                            CommentDmRunRepository runRepository,
                            SocialCommentRepository commentRepository,
                            LeadRepository leadRepository,
                            BookingRequestRepository bookingRepository,
                            CompanyChannelRepository channelRepository,
                            TenantRepository tenantRepository,
                            SocialCommentService socialCommentService,
                            AppProperties appProperties,
                            MetaProperties metaProperties,
                            RestTemplate restTemplate) {
        this.ruleRepository = ruleRepository;
        this.runRepository = runRepository;
        this.commentRepository = commentRepository;
        this.leadRepository = leadRepository;
        this.bookingRepository = bookingRepository;
        this.channelRepository = channelRepository;
        this.tenantRepository = tenantRepository;
        this.socialCommentService = socialCommentService;
        this.appProperties = appProperties;
        this.metaProperties = metaProperties;
        this.restTemplate = FacebookLeadSyncService.graphTemplate(restTemplate);
    }

    // ---------------------------------------------------------------- CRUD

    public Map<String, Object> overview(Tenant tenant) {
        List<CommentDmRule> rules = ruleRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        List<Map<String, Object>> ruleMaps = new ArrayList<Map<String, Object>>();
        for (CommentDmRule rule : rules) {
            ruleMaps.add(ruleMap(tenant, rule));
        }
        List<CommentDmRun> runs = runRepository.findByTenantIdOrderByCreatedAtDesc(
                tenant.getId(), PageRequest.of(0, 50));
        List<Map<String, Object>> runMaps = new ArrayList<Map<String, Object>>();
        for (CommentDmRun run : runs) {
            runMaps.add(runMap(run));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rules", ruleMaps);
        out.put("runs", runMaps);
        out.put("stats", statsFor(tenant, null));
        out.put("pendingMatched", pendingMatched(tenant));
        out.put("mock", Boolean.valueOf(mock()));
        out.put("dmSentLastHour", Long.valueOf(dmSentLastHour(tenant.getId())));
        return out;
    }

    public Map<String, Object> createRule(Tenant tenant, Map<String, Object> body) {
        CommentDmRule rule = new CommentDmRule();
        rule.setTenantId(tenant.getId());
        applyBody(rule, body);
        ruleRepository.save(rule);
        return ruleMap(tenant, rule);
    }

    public Map<String, Object> updateRule(Tenant tenant, Long ruleId, Map<String, Object> body) {
        CommentDmRule rule = requireRule(tenant, ruleId);
        applyBody(rule, body);
        rule.setUpdatedAt(Instant.now());
        ruleRepository.save(rule);
        return ruleMap(tenant, rule);
    }

    public Map<String, Object> setEnabled(Tenant tenant, Long ruleId, boolean enabled) {
        CommentDmRule rule = requireRule(tenant, ruleId);
        rule.setEnabled(enabled);
        rule.setUpdatedAt(Instant.now());
        ruleRepository.save(rule);
        return ruleMap(tenant, rule);
    }

    public void deleteRule(Tenant tenant, Long ruleId) {
        CommentDmRule rule = requireRule(tenant, ruleId);
        // Runs keep their rule name snapshot; history and stats stay readable.
        ruleRepository.delete(rule);
    }

    private CommentDmRule requireRule(Tenant tenant, Long ruleId) {
        return ruleRepository.findByIdAndTenantId(ruleId, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Automation rule not found."));
    }

    private void applyBody(CommentDmRule rule, Map<String, Object> body) {
        if (body == null) {
            throw new IllegalArgumentException("Rule details are required.");
        }
        String name = str(body.get("name"));
        String keyword = str(body.get("keyword"));
        String dmMessage = str(body.get("dmMessage"));
        if (blank(name)) {
            throw new IllegalArgumentException("Give the rule a name.");
        }
        if (blank(keyword)) {
            throw new IllegalArgumentException("Keyword is required.");
        }
        if (keyword.trim().length() > 128) {
            throw new IllegalArgumentException("Keyword is too long (max 128 characters).");
        }
        if (blank(dmMessage)) {
            throw new IllegalArgumentException("DM message is required.");
        }
        String channel = upper(str(body.get("channel")), CommentDmRule.CHANNEL_BOTH);
        if (!CommentDmRule.CHANNEL_FACEBOOK.equals(channel)
                && !CommentDmRule.CHANNEL_INSTAGRAM.equals(channel)
                && !CommentDmRule.CHANNEL_BOTH.equals(channel)) {
            throw new IllegalArgumentException("Channel must be Facebook, Instagram or both.");
        }
        String matchType = upper(str(body.get("matchType")), CommentDmRule.MATCH_CONTAINS);
        if (!CommentDmRule.MATCH_CONTAINS.equals(matchType)
                && !CommentDmRule.MATCH_EXACT.equals(matchType)) {
            throw new IllegalArgumentException("Match type must be contains or exact.");
        }
        String postScope = upper(str(body.get("postScope")), CommentDmRule.SCOPE_ALL);
        if (!CommentDmRule.SCOPE_ALL.equals(postScope)
                && !CommentDmRule.SCOPE_SPECIFIC.equals(postScope)) {
            throw new IllegalArgumentException("Post scope must be all posts or a specific post.");
        }
        String externalPostId = str(body.get("externalPostId"));
        if (CommentDmRule.SCOPE_SPECIFIC.equals(postScope) && blank(externalPostId)) {
            throw new IllegalArgumentException("Pick the post this rule applies to.");
        }
        String dmLink = str(body.get("dmLink"));
        if (!blank(dmLink) && !dmLink.trim().matches("(?i)^https?://\\S+$")) {
            throw new IllegalArgumentException("DM link must start with http:// or https://");
        }
        int rate = intValue(body.get("rateLimitPerHour"), 30);
        if (rate < 1 || rate > 500) {
            throw new IllegalArgumentException("Rate limit must be between 1 and 500 DMs per hour.");
        }
        rule.setName(clip(name.trim(), 255));
        rule.setChannel(channel);
        rule.setKeyword(keyword.trim());
        rule.setMatchType(matchType);
        rule.setPostScope(postScope);
        rule.setExternalPostId(CommentDmRule.SCOPE_SPECIFIC.equals(postScope)
                ? externalPostId.trim() : null);
        rule.setPostLabel(blank(str(body.get("postLabel"))) ? null
                : clip(str(body.get("postLabel")).trim(), 512));
        rule.setPublicReplyTemplate(blank(str(body.get("publicReplyTemplate"))) ? null
                : str(body.get("publicReplyTemplate")).trim());
        rule.setDmMessage(dmMessage.trim());
        rule.setDmLink(blank(dmLink) ? null : dmLink.trim());
        rule.setCaptureLead(boolValue(body.get("captureLead"), true));
        rule.setCrmTag(blank(str(body.get("crmTag"))) ? null
                : clip(str(body.get("crmTag")).trim(), 64));
        rule.setRateLimitPerHour(rate);
        if (body.containsKey("enabled")) {
            rule.setEnabled(boolValue(body.get("enabled"), true));
        }
    }

    // ------------------------------------------------------------ matching

    /** Lowercase, collapse whitespace, drop surrounding punctuation/emoji-free edges. */
    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String out = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        out = out.replaceAll("^[\\p{Punct}]+", "").replaceAll("[\\p{Punct}]+$", "").trim();
        return out;
    }

    static boolean keywordMatches(String matchType, String keyword, String commentText) {
        String key = normalize(keyword);
        String text = normalize(commentText);
        if (key.isEmpty() || text.isEmpty()) {
            return false;
        }
        if (CommentDmRule.MATCH_EXACT.equals(matchType)) {
            return text.equals(key);
        }
        return text.contains(key);
    }

    static boolean ruleMatches(CommentDmRule rule, String platform, String externalPostId,
                               String commentText) {
        if (!CommentDmRule.CHANNEL_BOTH.equals(rule.getChannel())
                && !rule.getChannel().equals(platform)) {
            return false;
        }
        if (CommentDmRule.SCOPE_SPECIFIC.equals(rule.getPostScope())) {
            if (rule.getExternalPostId() == null
                    || !rule.getExternalPostId().equals(externalPostId)) {
                return false;
            }
        }
        return keywordMatches(rule.getMatchType(), rule.getKeyword(), commentText);
    }

    /** {name} = commenter first name, {keyword}, {link}; link appended when no {link}. */
    static String render(String template, String authorName, String keyword, String link,
                         boolean appendLink) {
        if (template == null) {
            return null;
        }
        String first = "";
        if (!blank(authorName)) {
            String clean = authorName.trim().replaceFirst("^@", "");
            first = clean.split("\\s+")[0];
        }
        String out = template
                .replace("{name}", first)
                .replace("{keyword}", keyword == null ? "" : keyword)
                .replace("{link}", link == null ? "" : link);
        out = out.replaceAll("[ \\t]+", " ").replaceAll(" +\\n", "\n").trim();
        if (appendLink && !blank(link) && !template.contains("{link}")
                && !out.contains(link.trim())) {
            out = out + "\n" + link.trim();
        }
        return out;
    }

    // ----------------------------------------------------------- simulator

    /**
     * Dry-run a comment against every rule. Nothing is sent and no run row
     * is written, so stats stay clean.
     */
    public Map<String, Object> simulate(Tenant tenant, Map<String, Object> body) {
        String platform = upper(str(body == null ? null : body.get("channel")),
                CommentDmRule.CHANNEL_FACEBOOK);
        if (CommentDmRule.CHANNEL_BOTH.equals(platform)) {
            platform = CommentDmRule.CHANNEL_FACEBOOK;
        }
        String text = str(body == null ? null : body.get("commentText"));
        String authorName = str(body == null ? null : body.get("authorName"));
        String externalPostId = str(body == null ? null : body.get("externalPostId"));
        boolean ownAccount = boolValue(body == null ? null : body.get("fromPage"), false);

        List<CommentDmRule> rules = ruleRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        List<Map<String, Object>> results = new ArrayList<Map<String, Object>>();
        CommentDmRule winner = null;
        for (CommentDmRule rule : rules) {
            boolean matched = ruleMatches(rule, platform,
                    blank(externalPostId) ? null : externalPostId.trim(), text);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("ruleId", rule.getId());
            row.put("ruleName", rule.getName());
            row.put("enabled", Boolean.valueOf(rule.isEnabled()));
            row.put("matched", Boolean.valueOf(matched));
            if (matched) {
                row.put("publicReply", render(rule.getPublicReplyTemplate(), authorName,
                        rule.getKeyword(), rule.getDmLink(), false));
                row.put("dmMessage", render(rule.getDmMessage(), authorName,
                        rule.getKeyword(), rule.getDmLink(), true));
                row.put("captureLead", Boolean.valueOf(rule.isCaptureLead()));
                if (winner == null && rule.isEnabled() && !ownAccount) {
                    winner = rule;
                }
            }
            results.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("simulated", Boolean.TRUE);
        out.put("platform", platform);
        out.put("results", results);
        out.put("wouldFireRuleId", winner == null ? null : winner.getId());
        out.put("wouldFireRuleName", winner == null ? null : winner.getName());
        List<String> notes = new ArrayList<String>();
        if (ownAccount) {
            notes.add("Own-account comment: automation always skips the Page/IG account itself.");
        }
        if (winner == null && !ownAccount) {
            notes.add("No enabled rule matches this comment, so nothing would be sent.");
        }
        if (winner != null) {
            notes.add("First matching enabled rule wins; one DM per comment (dedupe).");
            long sent = dmSentLastHour(tenant.getId());
            if (sent >= winner.getRateLimitPerHour()) {
                notes.add("Rate limit reached (" + sent + "/" + winner.getRateLimitPerHour()
                        + " DMs in the last hour): the DM would wait for the next window.");
            }
            if (!channelConnected(tenant, platform)) {
                notes.add(platform + " is not connected for this company: a live run would fail until it is connected.");
            }
        }
        out.put("notes", notes);
        return out;
    }

    // -------------------------------------------------------------- running

    /** Pending (incl. failed-reply) comments an enabled rule would fire on. */
    public List<Map<String, Object>> pendingMatched(Tenant tenant) {
        List<CommentDmRule> rules = ruleRepository
                .findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(tenant.getId());
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (rules.isEmpty()) {
            return out;
        }
        for (SocialComment comment : pendingComments(tenant.getId(), 200)) {
            CommentDmRule rule = firstMatch(rules, comment);
            if (rule == null) {
                continue;
            }
            CommentDmRun existing = runRepository
                    .findByTenantIdAndExternalCommentId(tenant.getId(), comment.getExternalCommentId())
                    .orElse(null);
            if (existing != null && CommentDmRun.DELIVERY_SENT.equals(existing.getDmStatus())) {
                continue; // already DM'd: dedupe
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("commentId", comment.getId());
            row.put("platform", comment.getPlatform() == null ? null : comment.getPlatform().name());
            row.put("authorName", comment.getAuthorName());
            row.put("message", comment.getMessage());
            row.put("externalPostId", comment.getExternalPostId());
            row.put("commentedAt", comment.getCommentedAt() == null
                    ? null : comment.getCommentedAt().toString());
            row.put("ruleId", rule.getId());
            row.put("ruleName", rule.getName());
            row.put("keyword", rule.getKeyword());
            row.put("previousStatus", existing == null ? null : existing.getStatus());
            row.put("dmWindowOpen", Boolean.valueOf(dmWindowOpen(comment)));
            out.add(row);
            if (out.size() >= 100) {
                break;
            }
        }
        return out;
    }

    /**
     * Run enabled rules over pending comments now (oldest first). Also the
     * scheduled pass. Returns a summary; per-comment delivery status/error
     * lands on the run rows.
     */
    public Map<String, Object> runPending(Tenant tenant, int limit) {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("scanned", Integer.valueOf(0));
        summary.put("matched", Integer.valueOf(0));
        summary.put("sent", Integer.valueOf(0));
        summary.put("partial", Integer.valueOf(0));
        summary.put("failed", Integer.valueOf(0));
        summary.put("rateLimited", Integer.valueOf(0));
        summary.put("skippedOwn", Integer.valueOf(0));
        summary.put("skippedDuplicate", Integer.valueOf(0));
        summary.put("leadsCaptured", Integer.valueOf(0));

        AtomicBoolean flag = running.computeIfAbsent(tenant.getId(),
                k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            summary.put("skipped", "already-running");
            return summary;
        }
        try {
            List<CommentDmRule> rules = ruleRepository
                    .findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(tenant.getId());
            if (rules.isEmpty()) {
                return summary;
            }
            int size = limit <= 0 ? 25 : Math.min(limit, 100);
            List<SocialComment> pending = pendingComments(tenant.getId(), 200);
            int processed = 0;
            for (SocialComment comment : pending) {
                if (processed >= size) {
                    break;
                }
                summary.put("scanned", Integer.valueOf(((Integer) summary.get("scanned")).intValue() + 1));
                CommentDmRule rule = firstMatch(rules, comment);
                if (rule == null) {
                    continue;
                }
                processed++;
                summary.put("matched", Integer.valueOf(((Integer) summary.get("matched")).intValue() + 1));
                String outcome = execute(tenant, rule, comment, summary);
                if (summary.containsKey(outcome)) {
                    summary.put(outcome,
                            Integer.valueOf(((Integer) summary.get(outcome)).intValue() + 1));
                }
            }
            return summary;
        } finally {
            flag.set(false);
        }
    }

    /** Backstop pass: covers Instagram comments and anything sync missed. */
    @Scheduled(fixedDelay = 120000L, initialDelay = 90000L)
    public void runDue() {
        Set<Long> tenantIds = new HashSet<Long>();
        for (CommentDmRule rule : ruleRepository.findByEnabledTrue()) {
            if (rule.getTenantId() != null) {
                tenantIds.add(rule.getTenantId());
            }
        }
        for (Long tenantId : tenantIds) {
            Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
            if (tenant == null || !tenant.isActive() || tenant.isRemoved()) {
                continue;
            }
            try {
                runPending(tenant, 25);
            } catch (RuntimeException ex) {
                log.warn("Comment-to-DM pass failed for {}: {}", tenant.getCode(), ex.getMessage());
            }
        }
    }

    private List<SocialComment> pendingComments(Long tenantId, int limit) {
        return commentRepository.findByTenantIdAndReplyStatusInOrderByCommentedAtAsc(
                tenantId,
                Arrays.asList(SocialCommentStatus.PENDING, SocialCommentStatus.FAILED),
                PageRequest.of(0, limit));
    }

    private CommentDmRule firstMatch(List<CommentDmRule> rules, SocialComment comment) {
        String platform = comment.getPlatform() == null
                ? CommentDmRule.CHANNEL_FACEBOOK : comment.getPlatform().name();
        for (CommentDmRule rule : rules) {
            if (ruleMatches(rule, platform, comment.getExternalPostId(), comment.getMessage())) {
                return rule;
            }
        }
        return null;
    }

    private boolean dmWindowOpen(SocialComment comment) {
        Instant at = comment.getCommentedAt();
        return at == null || at.plusSeconds(PRIVATE_REPLY_WINDOW_SECONDS).isAfter(Instant.now());
    }

    /** Returns the summary counter key for this comment. */
    private String execute(Tenant tenant, CommentDmRule rule, SocialComment comment,
                           Map<String, Object> summary) {
        CommentDmRun run = runRepository
                .findByTenantIdAndExternalCommentId(tenant.getId(), comment.getExternalCommentId())
                .orElse(null);
        if (run != null && CommentDmRun.DELIVERY_SENT.equals(run.getDmStatus())) {
            return "skippedDuplicate"; // dedupe: this comment already got its DM
        }
        boolean fresh = run == null;
        if (fresh) {
            run = new CommentDmRun();
            run.setTenantId(tenant.getId());
            run.setExternalCommentId(comment.getExternalCommentId());
            run.setCreatedAt(Instant.now());
        }
        run.setRuleId(rule.getId());
        run.setRuleName(rule.getName());
        run.setSocialCommentId(comment.getId());
        run.setExternalPostId(comment.getExternalPostId());
        run.setPlatform(comment.getPlatform() == null
                ? CommentDmRule.CHANNEL_FACEBOOK : comment.getPlatform().name());
        run.setAuthorId(comment.getAuthorId());
        run.setAuthorName(comment.getAuthorName());
        run.setCommentText(comment.getMessage());
        run.setMatchedKeyword(rule.getKeyword());
        run.setMock(mock());
        run.setAttempts(run.getAttempts() + 1);
        run.setUpdatedAt(Instant.now());

        // Safeguard: never DM/reply to our own Page/IG account.
        if (comment.isFromPage() || isOwnAuthor(tenant, comment)) {
            run.setStatus(CommentDmRun.SKIPPED_OWN);
            run.setDmStatus(CommentDmRun.DELIVERY_SKIPPED);
            run.setPublicReplyStatus(CommentDmRun.DELIVERY_SKIPPED);
            run.setErrorMessage("Own-account comment skipped.");
            runRepository.save(run);
            return "skippedOwn";
        }

        // Safeguard: hourly DM rate limit for the company. The run row is
        // kept RATE_LIMITED and retried by the next pass / run-now.
        if (!CommentDmRun.DELIVERY_SENT.equals(run.getDmStatus())
                && dmSentLastHour(tenant.getId()) >= rule.getRateLimitPerHour()) {
            run.setStatus(CommentDmRun.RATE_LIMITED);
            run.setDmStatus(CommentDmRun.DELIVERY_SKIPPED);
            run.setErrorMessage("Rate limit reached (" + rule.getRateLimitPerHour()
                    + " DMs/hour). Will retry automatically.");
            runRepository.save(run);
            return "rateLimited";
        }

        List<String> errors = new ArrayList<String>();

        // 1) Private DM first, so a public "check your inbox" is never a lie.
        if (!CommentDmRun.DELIVERY_SENT.equals(run.getDmStatus())) {
            String dmText = render(rule.getDmMessage(), comment.getAuthorName(),
                    rule.getKeyword(), rule.getDmLink(), true);
            try {
                if (!dmWindowOpen(comment)) {
                    throw new IllegalStateException("Comment is older than 7 days — Meta no "
                            + "longer allows a private reply to it.");
                }
                String dmId = sendPrivateDm(tenant, comment, dmText);
                run.setDmStatus(CommentDmRun.DELIVERY_SENT);
                run.setDmExternalId(blank(dmId) ? null : dmId);
                run.setDmSentAt(Instant.now());
            } catch (RuntimeException ex) {
                run.setDmStatus(CommentDmRun.DELIVERY_FAILED);
                errors.add("DM failed: " + clip(ex.getMessage(), 400));
            }
        }

        // 2) Public reply template (optional), once only.
        if (!blank(rule.getPublicReplyTemplate())
                && !CommentDmRun.DELIVERY_SENT.equals(run.getPublicReplyStatus())) {
            String publicText = render(rule.getPublicReplyTemplate(), comment.getAuthorName(),
                    rule.getKeyword(), rule.getDmLink(), false);
            try {
                socialCommentService.postTemplateReply(tenant, comment, publicText);
                run.setPublicReplyStatus(CommentDmRun.DELIVERY_SENT);
                run.setPublicReplyExternalId(comment.getReplyExternalId());
            } catch (RuntimeException ex) {
                run.setPublicReplyStatus(CommentDmRun.DELIVERY_FAILED);
                errors.add("Public reply failed: " + clip(ex.getMessage(), 400));
            }
        } else if (blank(rule.getPublicReplyTemplate())) {
            run.setPublicReplyStatus(CommentDmRun.DELIVERY_NONE);
        }

        // 3) CRM lead capture, same keys as the existing comment lead sync.
        if (rule.isCaptureLead() && run.getLeadId() == null && !blank(comment.getAuthorId())) {
            try {
                LeadCapture capture = captureLead(tenant, rule, comment);
                run.setLeadId(capture.lead.getId());
                run.setLeadCreated(capture.created);
                if (capture.created) {
                    summary.put("leadsCaptured", Integer.valueOf(
                            ((Integer) summary.get("leadsCaptured")).intValue() + 1));
                }
            } catch (RuntimeException ex) {
                errors.add("Lead capture failed: " + clip(ex.getMessage(), 300));
            }
        }

        boolean dmSent = CommentDmRun.DELIVERY_SENT.equals(run.getDmStatus());
        boolean publicSent = CommentDmRun.DELIVERY_SENT.equals(run.getPublicReplyStatus());
        boolean publicWanted = !blank(rule.getPublicReplyTemplate());
        if (dmSent && (!publicWanted || publicSent)) {
            run.setStatus(CommentDmRun.SENT);
        } else if (dmSent || publicSent) {
            run.setStatus(CommentDmRun.PARTIAL);
        } else {
            run.setStatus(CommentDmRun.FAILED);
        }
        run.setErrorMessage(errors.isEmpty() ? null : clip(join(errors), 1000));
        runRepository.save(run);
        log.info("comment-dm tenant={} rule={} comment={} status={} dm={} public={}",
                tenant.getCode(), rule.getId(), comment.getExternalCommentId(),
                run.getStatus(), run.getDmStatus(), run.getPublicReplyStatus());
        if (CommentDmRun.SENT.equals(run.getStatus())) {
            return "sent";
        }
        return CommentDmRun.PARTIAL.equals(run.getStatus()) ? "partial" : "failed";
    }

    private boolean isOwnAuthor(Tenant tenant, SocialComment comment) {
        if (blank(comment.getAuthorId())) {
            return false;
        }
        String author = comment.getAuthorId().trim();
        CompanyChannel fb = channelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
        if (fb != null && (author.equals(trim(fb.getPageId()))
                || author.equals(trim(fb.getAccountId())))) {
            return true;
        }
        CompanyChannel ig = channelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
        return ig != null && (author.equals(trim(ig.getAccountId()))
                || author.equalsIgnoreCase(trim(ig.getAccountName())));
    }

    private long dmSentLastHour(Long tenantId) {
        return runRepository.countByTenantIdAndDmStatusAndDmSentAtGreaterThanEqual(
                tenantId, CommentDmRun.DELIVERY_SENT, Instant.now().minusSeconds(3600L));
    }

    private boolean channelConnected(Tenant tenant, String platform) {
        try {
            if (CommentDmRule.CHANNEL_INSTAGRAM.equals(platform)) {
                instagramCreds(tenant);
            } else {
                facebookCreds(tenant);
            }
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    // ------------------------------------------------------------- sending

    /**
     * Meta private reply to a comment. FB: /{comment-id}/private_replies.
     * IG: /{ig-id}/messages with recipient {"comment_id": ...}.
     */
    private String sendPrivateDm(Tenant tenant, SocialComment comment, String text) {
        if (mock()) {
            log.info("[MOCK SOCIAL] Comment-to-DM private reply on {}: {}",
                    comment.getExternalCommentId(), text);
            return "mock-dm-" + comment.getId();
        }
        boolean instagram = comment.getPlatform() == SocialPlatform.INSTAGRAM;
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        String url;
        if (instagram) {
            Creds creds = instagramCreds(tenant);
            url = GRAPH + "/" + creds.accountId + "/messages";
            form.add("recipient", "{\"comment_id\":\"" + comment.getExternalCommentId() + "\"}");
            form.add("message", "{\"text\":\"" + jsonEscape(text) + "\"}");
            form.add("access_token", creds.token);
        } else {
            Creds creds = facebookCreds(tenant);
            url = GRAPH + "/" + comment.getExternalCommentId() + "/private_replies";
            form.add("message", text);
            form.add("access_token", creds.token);
        }
        try {
            String body = restTemplate.postForEntity(url, form, String.class).getBody();
            String id = objectMapper.readTree(body == null ? "{}" : body).path("id").asText("");
            if (blank(id)) {
                id = objectMapper.readTree(body == null ? "{}" : body)
                        .path("message_id").asText("");
            }
            return id;
        } catch (Exception ex) {
            throw new IllegalStateException(metaError(ex), ex);
        }
    }

    private Creds facebookCreds(Tenant tenant) {
        CompanyChannel channel = channelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
        String pageId = firstPresent(channel == null ? null : channel.getPageId(),
                channel == null ? null : channel.getAccountId(),
                metaProperties.getGraph().getPageId());
        String token = firstPresent(channel == null ? null : channel.getPageAccessToken(),
                channel == null ? null : channel.getAccessToken(),
                metaProperties.getGraph().getPageAccessToken());
        if (blank(pageId) || blank(token) || pageId.startsWith("act_")) {
            throw new IllegalStateException(
                    "Facebook Page is not connected for this company.");
        }
        return new Creds(pageId.trim(), token.trim());
    }

    private Creds instagramCreds(Tenant tenant) {
        CompanyChannel channel = channelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
        String igId = channel == null ? null : channel.getAccountId();
        String token = firstPresent(channel == null ? null : channel.getPageAccessToken(),
                channel == null ? null : channel.getAccessToken(), null);
        if (blank(igId) || blank(token)) {
            throw new IllegalStateException("Instagram is not connected for this company.");
        }
        return new Creds(igId.trim(), token.trim());
    }

    private static final class Creds {
        private final String accountId;
        private final String token;

        private Creds(String accountId, String token) {
            this.accountId = accountId;
            this.token = token;
        }
    }

    // ---------------------------------------------------------- lead capture

    private static final class LeadCapture {
        private final Lead lead;
        private final boolean created;

        private LeadCapture(Lead lead, boolean created) {
            this.lead = lead;
            this.created = created;
        }
    }

    private LeadCapture captureLead(Tenant tenant, CommentDmRule rule, SocialComment comment) {
        boolean instagram = comment.getPlatform() == SocialPlatform.INSTAGRAM;
        String author = comment.getAuthorId().trim();
        String key = instagram ? "ig-comment:" + author.toLowerCase(Locale.ROOT)
                : "fb-comment:" + author;
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), key).orElse(null);
        boolean created = lead == null;
        if (created) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(key);
            lead.setStatus(LeadStatus.NEW);
            lead.setCreatedAt(Instant.now());
        }
        lead.setChannel(instagram ? "instagram" : "facebook");
        if (!blank(comment.getAuthorName()) && blank(lead.getName())) {
            lead.setName(clip(comment.getAuthorName().trim(), 128));
        }
        if (blank(lead.getReferralSource())) {
            lead.setReferralSource(clip("Comment-to-DM: " + rule.getName(), 128));
        }
        if (blank(lead.getCampaign())) {
            lead.setCampaign(clip("comment-dm:" + rule.getKeyword(), 128));
        }
        if (!blank(rule.getCrmTag())) {
            String tags = lead.getCrmTags();
            List<String> existing = new ArrayList<String>();
            if (!blank(tags)) {
                for (String tag : tags.split(",")) {
                    if (!blank(tag)) {
                        existing.add(tag.trim());
                    }
                }
            }
            boolean present = false;
            for (String tag : existing) {
                if (tag.equalsIgnoreCase(rule.getCrmTag().trim())) {
                    present = true;
                }
            }
            if (!present) {
                existing.add(rule.getCrmTag().trim());
                lead.setCrmTags(clip(join(existing), 500));
            }
        }
        lead.setLastMessageAt(Instant.now());
        return new LeadCapture(leadRepository.save(lead), created);
    }

    // --------------------------------------------------------------- stats

    /** Triggered / DM sent / leads / bookings, for one rule or the company. */
    public Map<String, Object> statsFor(Tenant tenant, Long ruleId) {
        List<CommentDmRun> runs = ruleId == null
                ? runRepository.findByTenantIdOrderByCreatedAtDesc(
                        tenant.getId(), PageRequest.of(0, 5000))
                : runRepository.findByTenantIdAndRuleId(tenant.getId(), ruleId);
        long triggered = 0;
        long dmSent = 0;
        long failed = 0;
        long rateLimited = 0;
        Set<Long> leadIds = new HashSet<Long>();
        for (CommentDmRun run : runs) {
            if (CommentDmRun.SKIPPED_OWN.equals(run.getStatus())) {
                continue;
            }
            triggered++;
            if (CommentDmRun.DELIVERY_SENT.equals(run.getDmStatus())) {
                dmSent++;
            }
            if (CommentDmRun.FAILED.equals(run.getStatus())) {
                failed++;
            }
            if (CommentDmRun.RATE_LIMITED.equals(run.getStatus())) {
                rateLimited++;
            }
            if (run.getLeadId() != null) {
                leadIds.add(run.getLeadId());
            }
        }
        long bookings = leadIds.isEmpty() ? 0L
                : bookingRepository.countByTenantIdAndLeadIdInAndStatusNotIn(
                        tenant.getId(), leadIds,
                        Arrays.asList("CANCELLED", "REJECTED", "SUPERSEDED"));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("triggered", Long.valueOf(triggered));
        out.put("dmSent", Long.valueOf(dmSent));
        out.put("leads", Long.valueOf(leadIds.size()));
        out.put("bookings", Long.valueOf(bookings));
        out.put("failed", Long.valueOf(failed));
        out.put("rateLimited", Long.valueOf(rateLimited));
        return out;
    }

    // ---------------------------------------------------------------- maps

    private Map<String, Object> ruleMap(Tenant tenant, CommentDmRule rule) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", rule.getId());
        m.put("name", rule.getName());
        m.put("channel", rule.getChannel());
        m.put("keyword", rule.getKeyword());
        m.put("matchType", rule.getMatchType());
        m.put("postScope", rule.getPostScope());
        m.put("externalPostId", rule.getExternalPostId());
        m.put("postLabel", rule.getPostLabel());
        m.put("publicReplyTemplate", rule.getPublicReplyTemplate());
        m.put("dmMessage", rule.getDmMessage());
        m.put("dmLink", rule.getDmLink());
        m.put("captureLead", Boolean.valueOf(rule.isCaptureLead()));
        m.put("crmTag", rule.getCrmTag());
        m.put("rateLimitPerHour", Integer.valueOf(rule.getRateLimitPerHour()));
        m.put("enabled", Boolean.valueOf(rule.isEnabled()));
        m.put("createdAt", rule.getCreatedAt() == null ? null : rule.getCreatedAt().toString());
        m.put("updatedAt", rule.getUpdatedAt() == null ? null : rule.getUpdatedAt().toString());
        m.put("stats", statsFor(tenant, rule.getId()));
        return m;
    }

    static Map<String, Object> runMap(CommentDmRun run) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", run.getId());
        m.put("ruleId", run.getRuleId());
        m.put("ruleName", run.getRuleName());
        m.put("platform", run.getPlatform());
        m.put("authorName", run.getAuthorName());
        m.put("commentText", run.getCommentText());
        m.put("matchedKeyword", run.getMatchedKeyword());
        m.put("externalPostId", run.getExternalPostId());
        m.put("status", run.getStatus());
        m.put("publicReplyStatus", run.getPublicReplyStatus());
        m.put("dmStatus", run.getDmStatus());
        m.put("dmSentAt", run.getDmSentAt() == null ? null : run.getDmSentAt().toString());
        m.put("leadId", run.getLeadId());
        m.put("leadCreated", Boolean.valueOf(run.isLeadCreated()));
        m.put("mock", Boolean.valueOf(run.isMock()));
        m.put("attempts", Integer.valueOf(run.getAttempts()));
        m.put("errorMessage", run.getErrorMessage());
        m.put("createdAt", run.getCreatedAt() == null ? null : run.getCreatedAt().toString());
        m.put("updatedAt", run.getUpdatedAt() == null ? null : run.getUpdatedAt().toString());
        return m;
    }

    // ------------------------------------------------------------- helpers

    private boolean mock() {
        return appProperties.getMockMeta().isEnabled()
                || appProperties.getMockSocial().isEnabled();
    }

    private static String metaError(Exception ex) {
        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        // Strip any access_token that leaked into a Graph error/URL.
        message = message.replaceAll("access_token=[^&\\s\"']+", "access_token=<redacted>");
        return clip(message, 500);
    }

    private static String jsonEscape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    private static String join(List<String> parts) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                out.append("; ");
            }
            out.append(parts.get(i));
        }
        return out.toString();
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String upper(String value, String fallback) {
        return blank(value) ? fallback : value.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean boolValue(Object value, boolean fallback) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        return value == null ? fallback : Boolean.parseBoolean(String.valueOf(value));
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String firstPresent(String... values) {
        for (String value : values) {
            if (!blank(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    static boolean blank(String value) {
        return value == null || value.trim().isEmpty()
                || "changeme".equalsIgnoreCase(value.trim());
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
