package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Weekly Facebook auto-post: when enabled, schedules one AI caption per selected weekday
 * via {@link SocialAutoPosterService}; the existing due-publisher posts it.
 */
@Service
public class SocialAutoPostService {

    private static final Logger log = LoggerFactory.getLogger(SocialAutoPostService.class);
    static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    private static final String ALL_DAYS = "1,2,3,4,5,6,7";
    private static final String CAPTION_INSTRUCTIONS =
            "Write one short Facebook Page post for this company. 2-4 warm sentences. "
                    + "Stay on-brand from CONTEXT. Do not invent prices or medical claims. "
                    + "Invite WhatsApp if helpful. No hashtag spam, no markdown.";

    private final TenantRepository tenantRepository;
    private final CompanyChannelRepository companyChannelRepository;
    private final SocialPostRepository socialPostRepository;
    private final SocialAutoPosterService socialAutoPosterService;
    private final RagService ragService;

    public SocialAutoPostService(TenantRepository tenantRepository,
                                 CompanyChannelRepository companyChannelRepository,
                                 SocialPostRepository socialPostRepository,
                                 SocialAutoPosterService socialAutoPosterService,
                                 RagService ragService) {
        this.tenantRepository = tenantRepository;
        this.companyChannelRepository = companyChannelRepository;
        this.socialPostRepository = socialPostRepository;
        this.socialAutoPosterService = socialAutoPosterService;
        this.ragService = ragService;
    }

    public Map<String, Object> statusFor(Tenant tenant) {
        boolean connected = facebookConnected(tenant);
        boolean enabled = tenant != null && tenant.isSocialAutoPost();
        Set<Integer> days = parseDays(tenant == null ? null : tenant.getSocialAutoPostDays());
        LocalDate today = LocalDate.now(ZONE);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("facebookConnected", Boolean.valueOf(connected));
        out.put("autoPostEnabled", Boolean.valueOf(enabled));
        out.put("autoPostLive", Boolean.valueOf(connected && enabled));
        out.put("autoPostHour", Integer.valueOf(tenant == null ? 9 : tenant.getSocialAutoPostHourOrDefault()));
        out.put("autoPostMinute", Integer.valueOf(tenant == null ? 0 : tenant.getSocialAutoPostMinuteOrDefault()));
        out.put("autoPostTime", String.format("%02d:%02d",
                Integer.valueOf(tenant == null ? 9 : tenant.getSocialAutoPostHourOrDefault()),
                Integer.valueOf(tenant == null ? 0 : tenant.getSocialAutoPostMinuteOrDefault())));
        out.put("autoPostContent", tenant == null || tenant.getSocialAutoPostContent() == null
                ? "" : tenant.getSocialAutoPostContent());
        out.put("autoPostDays", new ArrayList<Integer>(days));
        List<Map<String, Object>> week = new ArrayList<Map<String, Object>>();
        for (int iso = 1; iso <= 7; iso++) {
            Map<String, Object> cell = new LinkedHashMap<String, Object>();
            cell.put("isoDay", Integer.valueOf(iso));
            cell.put("selected", Boolean.valueOf(days.contains(Integer.valueOf(iso))));
            cell.put("enabled", Boolean.valueOf(enabled && days.contains(Integer.valueOf(iso))));
            boolean hasPost = false;
            if (iso == today.getDayOfWeek().getValue()) {
                hasPost = tenant != null && tenant.getId() != null
                        && socialPostRepository.existsByTenantIdAndUtmCampaign(tenant.getId(), campaignFor(today));
            }
            cell.put("hasPost", Boolean.valueOf(hasPost));
            week.add(cell);
        }
        out.put("autoPostWeek", week);
        return out;
    }

    @Transactional
    public Map<String, Object> setAutoPost(Tenant tenant, boolean enabled, List<Integer> days, Integer hour) {
        return setAutoPost(tenant, enabled, days, hour, null, null);
    }

    @Transactional
    public Map<String, Object> setAutoPost(Tenant tenant, boolean enabled, List<Integer> days, Integer hour,
                                           Integer minute, String content) {
        if (enabled && !facebookConnected(tenant)) {
            throw new IllegalStateException("Connect Facebook Page before turning on auto-post.");
        }
        if (enabled && days != null && days.isEmpty()) {
            throw new IllegalArgumentException("Choose at least one weekday for auto-post.");
        }
        tenant.setSocialAutoPost(enabled);
        if (days != null && !days.isEmpty()) {
            tenant.setSocialAutoPostDays(joinDays(days));
        } else if (enabled && (tenant.getSocialAutoPostDays() == null || tenant.getSocialAutoPostDays().trim().isEmpty())) {
            tenant.setSocialAutoPostDays(ALL_DAYS);
        }
        if (hour != null) {
            int h = hour.intValue();
            if (h < 0 || h > 23) {
                throw new IllegalArgumentException("Auto-post hour must be 0–23.");
            }
            tenant.setSocialAutoPostHour(Integer.valueOf(h));
        }
        if (minute != null) {
            int m = minute.intValue();
            if (m < 0 || m > 59) {
                throw new IllegalArgumentException("Auto-post minute must be 0–59.");
            }
            tenant.setSocialAutoPostMinute(Integer.valueOf(m));
        }
        if (content != null) {
            String trimmed = content.trim();
            if (trimmed.length() > 2000) {
                trimmed = trimmed.substring(0, 2000);
            }
            tenant.setSocialAutoPostContent(trimmed);
        }
        tenantRepository.save(tenant);
        if (enabled) {
            try {
                ensurePostForToday(tenant);
            } catch (RuntimeException ex) {
                log.warn("Auto-post enable scheduled today failed for {}: {}", tenant.getCode(), ex.getMessage());
            }
        }
        return statusFor(tenant);
    }

    /** Every 15 minutes: create today's auto-post when the local hour has arrived. */
    @Scheduled(fixedDelay = 900000L, initialDelay = 120000L)
    public void scheduleDueAutoPosts() {
        List<Tenant> tenants = tenantRepository.findBySocialAutoPostTrue();
        for (int i = 0; i < tenants.size(); i++) {
            Tenant tenant = tenants.get(i);
            try {
                ensurePostForToday(tenant);
            } catch (RuntimeException ex) {
                log.warn("Auto-post failed for {}: {}", tenant.getCode(), ex.getMessage());
            }
        }
    }

    @Transactional
    public SocialPost ensurePostForToday(Tenant tenant) {
        if (tenant == null || tenant.getId() == null || !tenant.isSocialAutoPost()) {
            return null;
        }
        if (!facebookConnected(tenant)) {
            return null;
        }
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        int iso = now.getDayOfWeek().getValue();
        if (!parseDays(tenant.getSocialAutoPostDays()).contains(Integer.valueOf(iso))) {
            return null;
        }
        if (!isDue(now.toLocalTime(), postTimeFor(tenant))) {
            return null;
        }
        String campaign = campaignFor(now.toLocalDate());
        if (socialPostRepository.existsByTenantIdAndUtmCampaign(tenant.getId(), campaign)) {
            return null;
        }
        String caption = generateCaption(tenant);
        Instant when = now.with(postTimeFor(tenant)).toInstant();
        if (when.isBefore(Instant.now().minusSeconds(60))) {
            when = Instant.now();
        }
        SocialPost saved = socialAutoPosterService.schedule(
                tenant, SocialPlatform.FACEBOOK, tenant.getLocale(), caption, null, when, campaign);
        log.info("Auto-post scheduled for {} campaign={}", tenant.getCode(), campaign);
        return saved;
    }

    private String generateCaption(Tenant tenant) {
        try {
            RagService.AskResult result = ragService.draft(
                    tenant,
                    "Write today's Facebook Page post.",
                    captionInstructions(tenant.getSocialAutoPostContent()),
                    null);
            if (result != null && result.getAnswer() != null && !result.getAnswer().trim().isEmpty()) {
                return result.getAnswer().trim();
            }
        } catch (RuntimeException ex) {
            log.warn("Auto-post caption AI failed for {}: {}", tenant.getCode(), ex.getMessage());
        }
        String name = tenant.getName() == null ? "us" : tenant.getName().trim();
        return "Hello from " + name + "! Message us on WhatsApp — we are happy to help.";
    }

    static LocalTime postTimeFor(Tenant tenant) {
        return LocalTime.of(tenant.getSocialAutoPostHourOrDefault(), tenant.getSocialAutoPostMinuteOrDefault());
    }

    static boolean isDue(LocalTime now, LocalTime postTime) {
        return now != null && postTime != null && !now.isBefore(postTime);
    }

    static String captionInstructions(String content) {
        if (content == null || content.trim().isEmpty()) {
            return CAPTION_INSTRUCTIONS;
        }
        return CAPTION_INSTRUCTIONS
                + " Follow the owner's content direction for topic, tone, products to promote and language: "
                + content.trim();
    }

    private boolean facebookConnected(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return false;
        }
        CompanyChannel channel = companyChannelRepository
                .findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
        return channel != null && channel.hasLogin();
    }

    static String campaignFor(LocalDate day) {
        return "auto-post-" + day.toString();
    }

    static Set<Integer> parseDays(String raw) {
        Set<Integer> out = new LinkedHashSet<Integer>();
        if (raw == null || raw.trim().isEmpty()) {
            for (int i = 1; i <= 7; i++) {
                out.add(Integer.valueOf(i));
            }
            return out;
        }
        String[] parts = raw.split(",");
        for (int i = 0; i < parts.length; i++) {
            try {
                int day = Integer.parseInt(parts[i].trim());
                if (day >= 1 && day <= 7) {
                    out.add(Integer.valueOf(day));
                }
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        if (out.isEmpty()) {
            for (int i = 1; i <= 7; i++) {
                out.add(Integer.valueOf(i));
            }
        }
        return out;
    }

    private static String joinDays(List<Integer> days) {
        Set<Integer> set = new LinkedHashSet<Integer>();
        for (int i = 0; i < days.size(); i++) {
            Integer day = days.get(i);
            if (day != null && day.intValue() >= 1 && day.intValue() <= 7) {
                set.add(day);
            }
        }
        if (set.isEmpty()) {
            return ALL_DAYS;
        }
        StringBuilder sb = new StringBuilder();
        for (Integer day : set) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(day.intValue());
        }
        return sb.toString();
    }
}
