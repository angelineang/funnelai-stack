package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SocialAutoPosterService {

    private static final Logger log = LoggerFactory.getLogger(SocialAutoPosterService.class);

    private final SocialPostRepository socialPostRepository;
    private final CompanyChannelRepository companyChannelRepository;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final LocaleService localeService;
    private final FunnelTrackingService funnelTrackingService;
    private final TelemetryService telemetryService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SocialAutoPosterService(SocialPostRepository socialPostRepository,
                                   CompanyChannelRepository companyChannelRepository,
                                   MetaProperties metaProperties,
                                   AppProperties appProperties,
                                   LocaleService localeService,
                                   FunnelTrackingService funnelTrackingService,
                                   TelemetryService telemetryService,
                                   RestTemplate restTemplate) {
        this.socialPostRepository = socialPostRepository;
        this.companyChannelRepository = companyChannelRepository;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.localeService = localeService;
        this.funnelTrackingService = funnelTrackingService;
        this.telemetryService = telemetryService;
        this.restTemplate = restTemplate;
    }

    @Transactional
    public SocialPost schedule(Tenant tenant, SocialPlatform platform, String locale,
                               String caption, String mediaUrl, Instant scheduledAt, String campaign) {
        boolean recordOnly = isRecordOnly(platform);
        if (!recordOnly && platform != SocialPlatform.FACEBOOK && platform != SocialPlatform.INSTAGRAM) {
            throw new IllegalArgumentException("That platform cannot be scheduled.");
        }
        if (caption == null || caption.trim().isEmpty()) {
            throw new IllegalArgumentException("Caption is required.");
        }
        if (platform == SocialPlatform.INSTAGRAM && (mediaUrl == null || mediaUrl.trim().isEmpty())) {
            throw new IllegalArgumentException("Instagram requires a media URL.");
        }
        String loc = locale == null ? tenant.getLocale() : locale;
        String footer = localeService.msg("social.post.footer", loc);
        String waLink = "https://wa.me/" + sanitizePhone(tenant.getWhatsappFrom())
                + "?text=" + encode("Hi, I saw your " + (campaign == null ? "promo" : campaign));

        SocialPost post = new SocialPost();
        post.setTenantId(tenant.getId());
        post.setPlatform(platform);
        post.setLocale(loc);
        post.setCaption(caption + "\n\n" + footer + "\n" + waLink);
        post.setMediaUrl(mediaUrl);
        post.setCtaWhatsappLink(waLink);
        post.setUtmCampaign(campaign);
        post.setScheduledAt(scheduledAt == null ? Instant.now() : scheduledAt);
        if (recordOnly) {
            post.setStatus(SocialPostStatus.NOT_SENT);
            post.setErrorMessage("Not sent. No provider key is stored for this network.");
            return socialPostRepository.save(post);
        }
        post.setStatus(SocialPostStatus.SCHEDULED);
        SocialPost saved = socialPostRepository.save(post);

        // Social view -> funnel AWARE (cheap tracking). Record-only networks are not a view.
        funnelTrackingService.trackAware(tenant, platform.name().toLowerCase(), campaign, loc);
        return saved;
    }

    @Scheduled(fixedDelay = 60000)
    public void publishDuePosts() {
        List<SocialPost> due = socialPostRepository
                .findByStatusAndScheduledAtLessThanEqual(SocialPostStatus.SCHEDULED, Instant.now());
        for (SocialPost post : due) {
            publishOne(post);
        }
    }

    @Transactional
    public SocialPost publishNow(Tenant tenant, Long postId) {
        if (tenant == null || tenant.getId() == null) {
            throw new PortalForbiddenException("Sign in again to open this company.");
        }
        SocialPost post = socialPostRepository.findById(postId)
                .orElseThrow(() -> new IllegalArgumentException("Post not found"));
        if (post.getTenantId() == null || !tenant.getId().equals(post.getTenantId())) {
            throw new PortalForbiddenException("This belongs to another company.");
        }
        return publishOne(post);
    }

    private SocialPost publishOne(SocialPost post) {
        String platform = post.getPlatform() == null ? "unknown" : post.getPlatform().name();
        String resource = "social/" + platform + "/post/" + post.getId();
        if (isRecordOnly(post.getPlatform())) {
            post.setStatus(SocialPostStatus.NOT_SENT);
            post.setPostedAt(null);
            post.setExternalPostId(null);
            post.setErrorMessage("Not sent. No provider key is stored for this network.");
            SocialPost saved = socialPostRepository.save(post);
            telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.publish",
                    resource, "{\"status\":\"NOT_SENT\"}", post.getTenantId(), null, 200);
            return saved;
        }
        try {
            if (appProperties.getMockSocial().isEnabled()) {
                post.setStatus(SocialPostStatus.POSTED);
                post.setPostedAt(Instant.now());
                post.setExternalPostId("mock-" + post.getId());
                log.info("[MOCK SOCIAL] posted {} : {}", post.getPlatform(), post.getCaption());
                SocialPost saved = socialPostRepository.save(post);
                telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.publish",
                        resource, "{\"status\":\"POSTED\",\"mock\":true}", post.getTenantId(), null, 200);
                return saved;
            }

            if (post.getPlatform() == SocialPlatform.FACEBOOK) {
                String id = postToFacebook(post);
                post.setExternalPostId(id);
            } else if (post.getPlatform() == SocialPlatform.INSTAGRAM) {
                String id = postToInstagram(post);
                post.setExternalPostId(id);
            } else {
                post.setErrorMessage("Platform not supported yet");
                post.setStatus(SocialPostStatus.FAILED);
                SocialPost saved = socialPostRepository.save(post);
                telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.publish",
                        resource, "{\"status\":\"FAILED\",\"error\":\"unsupported\"}", post.getTenantId(), null, 400);
                return saved;
            }
            post.setStatus(SocialPostStatus.POSTED);
            post.setPostedAt(Instant.now());
            post.setErrorMessage(null);
            SocialPost saved = socialPostRepository.save(post);
            telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.publish",
                    resource, "{\"status\":\"POSTED\",\"externalPostId\":\""
                            + (saved.getExternalPostId() == null ? "" : saved.getExternalPostId()) + "\"}",
                    post.getTenantId(), null, 200);
            return saved;
        } catch (Exception e) {
            log.error("Social publish failed", e);
            post.setStatus(SocialPostStatus.FAILED);
            post.setErrorMessage(e.getMessage());
            SocialPost saved = socialPostRepository.save(post);
            String err = e.getMessage() == null ? "failed" : e.getMessage().replace("\"", "'");
            telemetryService.recordOutbound(TelemetryService.MODULE_SOCIAL, "social.publish",
                    resource, "{\"status\":\"FAILED\",\"error\":\"" + err + "\"}", post.getTenantId(), null, 500);
            return saved;
        }
    }

    private String postToFacebook(SocialPost post) throws Exception {
        CompanyChannel channel = facebookChannel(post.getTenantId());
        String pageId = firstPresent(channel == null ? null : channel.getPageId(),
                channel == null ? null : channel.getAccountId(),
                metaProperties.getGraph().getPageId());
        String token = firstPresent(channel == null ? null : channel.getPageAccessToken(),
                channel == null ? null : channel.getAccessToken(),
                metaProperties.getGraph().getPageAccessToken());
        if (blank(pageId) || blank(token)) {
            throw new IllegalStateException(
                    "Facebook Page is not connected for this company (and META_PAGE_ID / META_PAGE_ACCESS_TOKEN are empty).");
        }
        String url = "https://graph.facebook.com/v21.0/" + pageId + "/feed";
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("message", post.getCaption());
        form.add("access_token", token);
        ResponseEntity<String> resp = restTemplate.postForEntity(url, form, String.class);
        JsonNode node = objectMapper.readTree(resp.getBody());
        String id = node.path("id").asText();
        if (blank(id)) {
            throw new IllegalStateException("Facebook did not return a post id.");
        }
        return id;
    }

    private String postToInstagram(SocialPost post) throws Exception {
        // Minimal IG content publishing flow (requires public media URL)
        CompanyChannel channel = companyChannel(post.getTenantId(), "instagram");
        String igId = firstPresent(channel == null ? null : channel.getAccountId(),
                metaProperties.getGraph().getInstagramBusinessId());
        String token = firstPresent(channel == null ? null : channel.getPageAccessToken(),
                channel == null ? null : channel.getAccessToken(),
                metaProperties.getGraph().getPageAccessToken());
        if (blank(igId) || blank(token)) {
            throw new IllegalStateException(
                    "Instagram is not connected for this company (and META_IG_BUSINESS_ID / page token are empty).");
        }
        if (post.getMediaUrl() == null || post.getMediaUrl().trim().isEmpty()) {
            throw new IllegalStateException("Instagram requires mediaUrl");
        }
        String createUrl = "https://graph.facebook.com/v21.0/" + igId + "/media";
        MultiValueMap<String, String> create = new LinkedMultiValueMap<String, String>();
        create.add("image_url", post.getMediaUrl());
        create.add("caption", post.getCaption());
        create.add("access_token", token);
        ResponseEntity<String> created = restTemplate.postForEntity(createUrl, create, String.class);
        String creationId = objectMapper.readTree(created.getBody()).path("id").asText();

        String publishUrl = "https://graph.facebook.com/v21.0/" + igId + "/media_publish";
        MultiValueMap<String, String> publish = new LinkedMultiValueMap<String, String>();
        publish.add("creation_id", creationId);
        publish.add("access_token", token);
        ResponseEntity<String> published = restTemplate.postForEntity(publishUrl, publish, String.class);
        return objectMapper.readTree(published.getBody()).path("id").asText();
    }

    private CompanyChannel facebookChannel(Long tenantId) {
        return companyChannel(tenantId, "facebook");
    }

    private CompanyChannel companyChannel(Long tenantId, String platform) {
        if (tenantId == null || blank(platform)) {
            return null;
        }
        return companyChannelRepository.findByTenantIdAndPlatform(tenantId, platform).orElse(null);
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

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty() || "changeme".equalsIgnoreCase(value.trim());
    }

    /** One infinite-scroll page of posts (default 20), newest first. */
    public Map<String, Object> postsPage(Long tenantId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? 20 : Math.min(size, 50);
        org.springframework.data.domain.Page<SocialPost> result = socialPostRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId,
                        org.springframework.data.domain.PageRequest.of(safePage, safeSize));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("posts", result.getContent());
        out.put("page", Integer.valueOf(safePage));
        out.put("size", Integer.valueOf(safeSize));
        out.put("total", Long.valueOf(result.getTotalElements()));
        out.put("hasMore", Boolean.valueOf(result.hasNext()));
        return out;
    }

    public Map<String, Object> listForTenant(Long tenantId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("posts", socialPostRepository.findByTenantIdOrderByCreatedAtDesc(tenantId));
        out.put("platforms", platformCatalog(tenantId));
        // autoPost / autoReply / comments filled by SocialController
        return out;
    }

    private List<Map<String, Object>> platformCatalog(Long tenantId) {
        List<CompanyChannel> linked = companyChannelRepository.findByTenantId(tenantId);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(platformRow("facebook", "FACEBOOK", linked, true, false));
        rows.add(platformRow("instagram", "INSTAGRAM", linked, true, false));
        rows.add(platformRow("tiktok", "TIKTOK", linked, true, true));
        rows.add(platformRow("xhs", "XHS", linked, true, true));
        rows.add(platformRow("telegram", "TELEGRAM", linked, true, true));
        rows.add(platformRow("facebook-groups", "FACEBOOK_GROUPS", linked, false, false));
        rows.add(platformRow("linkedin", "LINKEDIN", linked, true, true));
        rows.add(platformRow("x", "X", linked, false, false));
        rows.add(platformRow("youtube-shorts", "YOUTUBE_SHORTS", linked, true, true));
        rows.add(platformRow("google-business", "GOOGLE_BUSINESS", linked, true, true));
        return rows;
    }

    private static CompanyChannel findChannel(List<CompanyChannel> linked, String id) {
        for (CompanyChannel row : linked) {
            if (id.equals(row.getPlatform())) {
                return row;
            }
        }
        return null;
    }

    private static boolean isRecordOnly(SocialPlatform platform) {
        return platform == SocialPlatform.TIKTOK
                || platform == SocialPlatform.XHS
                || platform == SocialPlatform.LINKEDIN
                || platform == SocialPlatform.YOUTUBE_SHORTS
                || platform == SocialPlatform.GOOGLE_BUSINESS
                || platform == SocialPlatform.TELEGRAM;
    }

    private static Map<String, Object> platformRow(String id, String code, List<CompanyChannel> linked, boolean schedulable, boolean recordOnly) {
        CompanyChannel match = findChannel(linked, id);
        boolean connected = match != null && match.hasLogin();
        String name = connected && match.getAccountName() != null ? match.getAccountName().trim() : "";
        String state = connected ? "connected" : "not-connected";
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("code", code);
        row.put("state", state);
        row.put("connected", Boolean.valueOf(connected));
        row.put("accountName", name);
        row.put("schedulable", Boolean.valueOf(schedulable));
        row.put("recordOnly", Boolean.valueOf(recordOnly));
        return row;
    }

    private String sanitizePhone(String phone) {
        if (phone == null) return "";
        return phone.replace("+", "").replace(" ", "");
    }

    private String encode(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
