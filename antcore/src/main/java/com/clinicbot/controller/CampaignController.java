package com.clinicbot.controller;

import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaCampaign;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaCampaignRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.clinicbot.service.CampaignService;
import com.clinicbot.service.MetaWhatsAppService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RecoveryAutomationService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WhatsApp Campaigns portal API. Promo events stay in Promo event (the offer
 * definition); a campaign is the broadcast that sends a promo to an audience.
 */
@RestController
@RequestMapping("/api/campaigns")
public class CampaignController {

    private final PortalAuthService portalAuthService;
    private final CampaignService campaigns;
    private final MetaWhatsAppService meta;
    private final WaCampaignRepository campaignRepo;
    private final WaTemplateRepository templateRepo;
    private final PromotionRepository promotionRepo;
    private final TenantRepository tenantRepo;
    private final RecoveryAutomationService recovery;

    public CampaignController(PortalAuthService portalAuthService, CampaignService campaigns,
                              MetaWhatsAppService meta, WaCampaignRepository campaignRepo,
                              WaTemplateRepository templateRepo, PromotionRepository promotionRepo,
                              TenantRepository tenantRepo, RecoveryAutomationService recovery) {
        this.portalAuthService = portalAuthService;
        this.campaigns = campaigns;
        this.meta = meta;
        this.campaignRepo = campaignRepo;
        this.templateRepo = templateRepo;
        this.promotionRepo = promotionRepo;
        this.tenantRepo = tenantRepo;
        this.recovery = recovery;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> overview(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("wabaConfigured", campaigns.wabaId(tenant) != null);
        out.put("wabaId", tenant.getMetaWabaId());
        out.put("tokenConfigured", meta.tokenConfigured());
        out.put("mockMeta", meta.mockEnabled());
        Map<String, Object> rates = new LinkedHashMap<String, Object>();
        rates.put("MARKETING", meta.rateRm("MARKETING"));
        rates.put("UTILITY", meta.rateRm("UTILITY"));
        rates.put("AUTHENTICATION", meta.rateRm("AUTHENTICATION"));
        out.put("ratesRm", rates);
        out.put("presets", campaigns.presetCounts(tenant));
        out.put("birthday", campaigns.birthdayView(tenant));
        out.put("recovery", recovery.view(tenant));

        List<Map<String, Object>> templates = new ArrayList<Map<String, Object>>();
        for (WaTemplate template : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            templates.add(campaigns.templateView(template));
        }
        out.put("templates", templates);

        List<Map<String, Object>> promos = new ArrayList<Map<String, Object>>();
        for (Promotion promo : promotionRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            promos.add(campaigns.promoView(promo));
        }
        out.put("promos", promos);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        long monthSent = 0;
        long monthRead = 0;
        long monthDelivered = 0;
        long monthReplied = 0;
        double monthRevenue = 0;
        int monthCampaigns = 0;
        Instant monthStart = LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"))
                .withDayOfMonth(1).atStartOfDay(ZoneId.of("Asia/Kuala_Lumpur")).toInstant();
        for (WaCampaign campaign : campaignRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            Map<String, Object> view = campaigns.campaignView(campaign, false);
            rows.add(view);
            if (campaign.getSentAt() != null && !campaign.getSentAt().isBefore(monthStart)) {
                monthCampaigns++;
                Map<?, ?> stats = (Map<?, ?>) view.get("stats");
                monthSent += number(stats.get("sent"));
                monthDelivered += number(stats.get("delivered"));
                monthRead += number(stats.get("read"));
                monthReplied += number(stats.get("replied"));
                monthRevenue += ((Number) stats.get("revenueRm")).doubleValue();
            }
        }
        out.put("campaigns", rows);
        Map<String, Object> month = new LinkedHashMap<String, Object>();
        month.put("sent", monthSent);
        month.put("campaigns", monthCampaigns);
        month.put("readRate", monthDelivered == 0 ? 0
                : Math.round(1000.0 * monthRead / monthDelivered) / 10.0);
        month.put("replied", monthReplied);
        month.put("revenueRm", Math.round(monthRevenue * 100.0) / 100.0);
        out.put("month", month);
        return out;
    }

    /** Save the tenant's WhatsApp Business Account id (for template sync). */
    @PatchMapping("/{tenantCode}/settings")
    public Map<String, Object> settings(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode,
                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (body.containsKey("wabaId")) {
            String wabaId = CampaignServiceText.text(body.get("wabaId")).trim();
            tenant.setMetaWabaId(wabaId.isEmpty() ? null : wabaId);
            tenantRepo.save(tenant);
        }
        return overview(auth, tenantCode);
    }

    @PostMapping("/{tenantCode}/preview")
    public Map<String, Object> preview(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @PathVariable String tenantCode,
                                       @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return campaigns.preview(tenant, CampaignServiceText.map(body.get("segment")),
                CampaignServiceText.longOrNull(body.get("templateId")), body.get("dripSteps"));
    }

    @PostMapping("/{tenantCode}")
    public Map<String, Object> create(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode,
                                      @RequestBody Map<String, Object> body) {
        String mode = CampaignServiceText.text(body.get("mode"));
        boolean sending = "now".equals(mode) || "schedule".equals(mode);
        Tenant tenant = sending
                ? portalAuthService.requireCampaignSender(auth, tenantCode)
                : portalAuthService.requireTenant(auth, tenantCode);
        WaCampaign campaign = campaigns.create(tenant, body, portalAuthService.actorLabel(auth));
        return campaigns.campaignView(campaign, true);
    }

    @GetMapping("/{tenantCode}/{id}")
    public Map<String, Object> detail(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return campaigns.campaignView(campaigns.requireCampaign(tenant, id), true);
    }

    @PostMapping("/{tenantCode}/{id}/send")
    public Map<String, Object> send(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode, @PathVariable Long id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireCampaignSender(auth, tenantCode);
        boolean ownerConfirmed = body != null && Boolean.TRUE.equals(body.get("ownerConfirmed"));
        return campaigns.campaignView(campaigns.sendNow(tenant, id,
                portalAuthService.actorLabel(auth), ownerConfirmed), true);
    }

    @PostMapping("/{tenantCode}/{id}/cancel")
    public Map<String, Object> cancel(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return campaigns.campaignView(campaigns.cancel(tenant, id), false);
    }

    /** Manual revenue credited to the campaign as a whole. */
    @PatchMapping("/{tenantCode}/{id}")
    public Map<String, Object> patch(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode, @PathVariable Long id,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        WaCampaign campaign = campaigns.requireCampaign(tenant, id);
        if (body.containsKey("manualRevenueRm")) {
            Object value = body.get("manualRevenueRm");
            campaign.setManualRevenueRm(value == null || "".equals(String.valueOf(value).trim())
                    ? null : Double.valueOf(String.valueOf(value)));
        }
        if (body.containsKey("name")) {
            String name = CampaignServiceText.text(body.get("name")).trim();
            if (!name.isEmpty()) {
                campaign.setName(name);
            }
        }
        campaign.setUpdatedAt(Instant.now());
        return campaigns.campaignView(campaignRepo.save(campaign), true);
    }

    @DeleteMapping("/{tenantCode}/{id}")
    public Map<String, Object> delete(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        WaCampaign campaign = campaigns.requireCampaign(tenant, id);
        if (!WaCampaign.DRAFT.equals(campaign.getStatus())
                && !WaCampaign.CANCELLED.equals(campaign.getStatus())) {
            throw new IllegalArgumentException("Only draft or cancelled campaigns can be deleted.");
        }
        for (WaCampaign child : campaignRepo.findByParentCampaignIdOrderByDripStepAsc(campaign.getId())) {
            if (WaCampaign.DRAFT.equals(child.getStatus())
                    || WaCampaign.CANCELLED.equals(child.getStatus())) {
                campaignRepo.delete(child);
            }
        }
        campaignRepo.delete(campaign);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", true);
        return out;
    }

    @PostMapping("/{tenantCode}/{id}/recipients/{recipientId}/conversion")
    public Map<String, Object> conversion(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @PathVariable String tenantCode, @PathVariable Long id,
                                          @PathVariable Long recipientId,
                                          @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        boolean converted = Boolean.TRUE.equals(body.get("converted"));
        Object revenue = body.get("revenueRm");
        Double revenueRm = revenue == null || "".equals(String.valueOf(revenue).trim())
                ? null : Double.valueOf(String.valueOf(revenue));
        campaigns.markConversion(tenant, id, recipientId, converted, revenueRm);
        return campaigns.campaignView(campaigns.requireCampaign(tenant, id), true);
    }

    // ---------- templates ----------

    @PostMapping("/{tenantCode}/templates/sync")
    public Map<String, Object> syncTemplates(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        int synced = campaigns.syncTemplates(tenant);
        Map<String, Object> out = overview(auth, tenantCode);
        out.put("synced", synced);
        return out;
    }

    /** One-click starter pack: promo/birthday/winback/stamp templates EN/BM/ZH submitted to Meta. */
    @PostMapping("/{tenantCode}/templates/starters")
    public Map<String, Object> starterTemplates(@RequestHeader(value = "Authorization", required = false) String auth,
                                                @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> result = campaigns.createStarterTemplates(tenant);
        Map<String, Object> out = overview(auth, tenantCode);
        out.put("starterResult", result);
        return out;
    }

    // ---------- birthday automation ----------

    @PatchMapping("/{tenantCode}/birthday")
    public Map<String, Object> birthdaySettings(@RequestHeader(value = "Authorization", required = false) String auth,
                                                @PathVariable String tenantCode,
                                                @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("birthday", campaigns.updateBirthdaySettings(tenant, body));
        return out;
    }

    /** Run today's birthday sends now (same rules as the daily 9am job). */
    @PostMapping("/{tenantCode}/birthday/run")
    public Map<String, Object> birthdayRun(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireCampaignSender(auth, tenantCode);
        return campaigns.runBirthdayAutomation(tenant,
                LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")));
    }

    // ---------- recovery automations (P1e, one home: WhatsApp Campaigns) ----------

    /** Owner/admin only: enable/disable each recovery kind, delay, cap, template. */
    @PatchMapping("/{tenantCode}/recovery")
    public Map<String, Object> recoverySettings(@RequestHeader(value = "Authorization", required = false) String auth,
                                                @PathVariable String tenantCode,
                                                @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireCampaignSender(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("recovery", recovery.updateSettings(tenant, body));
        return out;
    }

    /** Run due recovery sends now (same rules as the 15-minute scheduler). */
    @PostMapping("/{tenantCode}/recovery/run")
    public Map<String, Object> recoveryRun(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireCampaignSender(auth, tenantCode);
        return recovery.run(tenant, Instant.now());
    }

    @PatchMapping("/{tenantCode}/audience/{leadId}/birthday")
    public Map<String, Object> leadBirthday(@RequestHeader(value = "Authorization", required = false) String auth,
                                            @PathVariable String tenantCode, @PathVariable Long leadId,
                                            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Object value = body.get("birthday");
        return campaigns.leadView(campaigns.setBirthday(tenant, leadId,
                value == null ? null : String.valueOf(value)));
    }

    @PostMapping("/{tenantCode}/templates")
    public Map<String, Object> createTemplate(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode,
                                              @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return campaigns.createTemplate(tenant, body);
    }

    @DeleteMapping("/{tenantCode}/templates/{id}")
    public Map<String, Object> deleteTemplate(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        WaTemplate template = templateRepo.findByIdAndTenantId(id, tenant.getId()).orElse(null);
        if (template != null) {
            if (template.isApproved()) {
                throw new IllegalArgumentException("Approved templates are managed in Meta WhatsApp Manager; sync to refresh status.");
            }
            templateRepo.delete(template);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", true);
        return out;
    }

    // ---------- audience & opt-in ----------

    @GetMapping("/{tenantCode}/audience")
    public Map<String, Object> audience(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode,
                                        @RequestParam(required = false) String channel,
                                        @RequestParam(required = false) String stage,
                                        @RequestParam(required = false) String tag,
                                        @RequestParam(required = false) String optIn,
                                        @RequestParam(required = false) String converted,
                                        @RequestParam(required = false) String lastInteraction,
                                        @RequestParam(required = false) String bookingStatus) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> segment = new LinkedHashMap<String, Object>();
        segment.put("channel", channel == null ? "any" : channel);
        segment.put("stage", stage == null ? "any" : stage);
        segment.put("tag", tag == null ? "" : tag);
        segment.put("optIn", optIn == null ? "any" : optIn);
        segment.put("converted", converted == null ? "any" : converted);
        segment.put("lastInteraction", lastInteraction == null ? "any" : lastInteraction);
        segment.put("bookingStatus", bookingStatus == null ? "any" : bookingStatus);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (com.clinicbot.domain.Lead lead : campaigns.audienceList(tenant, segment)) {
            if (rows.size() >= 500) {
                break;
            }
            rows.add(campaigns.leadView(lead));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("contacts", rows);
        out.put("presets", campaigns.presetCounts(tenant));
        return out;
    }

    @PatchMapping("/{tenantCode}/audience/{leadId}/opt-in")
    public Map<String, Object> optIn(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode, @PathVariable Long leadId,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        boolean optIn = Boolean.TRUE.equals(body.get("optIn"));
        return campaigns.leadView(campaigns.setOptIn(tenant, leadId, optIn, "staff",
                portalAuthService.actorLabel(auth)));
    }

    @PostMapping("/{tenantCode}/audience/opt-in-bulk")
    public Map<String, Object> optInBulk(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode,
                                         @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        boolean optIn = Boolean.TRUE.equals(body.get("optIn"));
        if (optIn && !Boolean.TRUE.equals(body.get("consentAttested"))) {
            throw new IllegalArgumentException("Confirm these contacts agreed to receive WhatsApp offers before marking them opted in.");
        }
        List<Long> leadIds = new ArrayList<Long>();
        Object ids = body.get("leadIds");
        if (ids instanceof List) {
            for (Object id : (List<?>) ids) {
                Long parsed = CampaignServiceText.longOrNull(id);
                if (parsed != null) {
                    leadIds.add(parsed);
                }
            }
        }
        Map<String, Object> segment = body.get("segment") instanceof Map
                ? CampaignServiceText.map(body.get("segment")) : null;
        int changed = campaigns.setOptInBulk(tenant, leadIds, segment, optIn, "bulk-staff",
                portalAuthService.actorLabel(auth));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("changed", changed);
        out.put("presets", campaigns.presetCounts(tenant));
        return out;
    }

    /** Append-only opt-in/out history (source + time) for one contact. */
    @GetMapping("/{tenantCode}/audience/{leadId}/opt-in-history")
    public Map<String, Object> optInHistory(@RequestHeader(value = "Authorization", required = false) String auth,
                                            @PathVariable String tenantCode, @PathVariable Long leadId) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("history", campaigns.optInHistory(tenant, leadId));
        return out;
    }

    private static long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    /** Small shared parsing helpers (kept out of CampaignService's public API). */
    static final class CampaignServiceText {
        private CampaignServiceText() {
        }

        static String text(Object value) {
            return value == null ? "" : String.valueOf(value);
        }

        static Long longOrNull(Object value) {
            if (value == null || "".equals(String.valueOf(value).trim())) {
                return null;
            }
            try {
                return Long.valueOf(String.valueOf(value).trim().replaceAll("\\.0$", ""));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        @SuppressWarnings("unchecked")
        static Map<String, Object> map(Object value) {
            return value instanceof Map ? (Map<String, Object>) value
                    : new LinkedHashMap<String, Object>();
        }
    }
}
