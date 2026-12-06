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
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SocialAutoPosterService(SocialPostRepository socialPostRepository,
                                   CompanyChannelRepository companyChannelRepository,
                                   MetaProperties metaProperties,
                                   AppProperties appProperties,
                                   LocaleService localeService,
                                   FunnelTrackingService funnelTrackingService,
                                   RestTemplate restTemplate) {
        this.socialPostRepository = socialPostRepository;
        this.companyChannelRepository = companyChannelRepository;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.localeService = localeService;
        this.funnelTrackingService = funnelTrackingService;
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
        if (isRecordOnly(post.getPlatform())) {
            post.setStatus(SocialPostStatus.NOT_SENT);
            post.setPostedAt(null);
            post.setExternalPostId(null);
            post.setErrorMessage("Not sent. No provider key is stored for this network.");
            return socialPostRepository.save(post);
        }
        try {
            if (appProperties.getMockSocial().isEnabled()) {
                post.setStatus(SocialPostStatus.POSTED);
                post.setPostedAt(Instant.now());
                post.setExternalPostId("mock-" + post.getId());
                log.info("[MOCK SOCIAL] posted {} : {}", post.getPlatform(), post.getCaption());
                return socialPostRepository.save(post);
            }

            if (post.getPlatform() == SocialPlatform.FACEBOOK) {
                String id = postToFacebook(post.getCaption());
                post.setExternalPostId(id);
            } else if (post.getPlatform() == SocialPlatform.INSTAGRAM) {
                String id = postToInstagram(post);
                post.setExternalPostId(id);
            } else {
                post.setErrorMessage("Platform not supported yet");
                post.setStatus(SocialPostStatus.FAILED);
                return socialPostRepository.save(post);
            }
            post.setStatus(SocialPostStatus.POSTED);
            post.setPostedAt(Instant.now());
            return socialPostRepository.save(post);
        } catch (Exception e) {
            log.error("Social publish failed", e);
            post.setStatus(SocialPostStatus.FAILED);
            post.setErrorMessage(e.getMessage());
            return socialPostRepository.save(post);
        }
    }

    private String postToFacebook(String message) throws Exception {
        String pageId = metaProperties.getGraph().getPageId();
        String url = "https://graph.facebook.com/v21.0/" + pageId + "/feed";
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("message", message);
        form.add("access_token", metaProperties.getGraph().getPageAccessToken());
        ResponseEntity<String> resp = restTemplate.postForEntity(url, form, String.class);
        JsonNode node = objectMapper.readTree(resp.getBody());
        return node.path("id").asText();
    }

    private String postToInstagram(SocialPost post) throws Exception {
        // Minimal IG content publishing flow (requires public media URL)
        String igId = metaProperties.getGraph().getInstagramBusinessId();
        if (igId == null || igId.trim().isEmpty()) {
            throw new IllegalStateException("Instagram business id not configured");
        }
        if (post.getMediaUrl() == null || post.getMediaUrl().trim().isEmpty()) {
            throw new IllegalStateException("Instagram requires mediaUrl");
        }
        String createUrl = "https://graph.facebook.com/v21.0/" + igId + "/media";
        MultiValueMap<String, String> create = new LinkedMultiValueMap<String, String>();
        create.add("image_url", post.getMediaUrl());
        create.add("caption", post.getCaption());
        create.add("access_token", metaProperties.getGraph().getPageAccessToken());
        ResponseEntity<String> created = restTemplate.postForEntity(createUrl, create, String.class);
        String creationId = objectMapper.readTree(created.getBody()).path("id").asText();

        String publishUrl = "https://graph.facebook.com/v21.0/" + igId + "/media_publish";
        MultiValueMap<String, String> publish = new LinkedMultiValueMap<String, String>();
        publish.add("creation_id", creationId);
        publish.add("access_token", metaProperties.getGraph().getPageAccessToken());
        ResponseEntity<String> published = restTemplate.postForEntity(publishUrl, publish, String.class);
        return objectMapper.readTree(published.getBody()).path("id").asText();
    }

    public Map<String, Object> listForTenant(Long tenantId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("posts", socialPostRepository.findByTenantIdOrderByCreatedAtDesc(tenantId));
        out.put("platforms", platformCatalog(tenantId));
        out.put("autoPostLive", Boolean.FALSE);
        out.put("autoReply", "not-connected");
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
        String state = "not-connected";
        if (connected && ("facebook".equals(id) || "instagram".equals(id))) {
            state = "r1-schedule";
        } else if (connected) {
            state = "connected";
        }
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
