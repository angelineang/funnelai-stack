package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.FunnelTrackingService;
import com.clinicbot.service.TenantService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CompanyController {

    private final TenantService tenantService;
    private final LeadRepository leadRepository;
    private final ChatLogRepository chatLogRepository;
    private final FunnelEventRepository funnelEventRepository;
    private final FunnelTrackingService funnelTrackingService;
    private final ConversationService conversationService;

    public CompanyController(TenantService tenantService,
                             LeadRepository leadRepository,
                             ChatLogRepository chatLogRepository,
                             FunnelEventRepository funnelEventRepository,
                             FunnelTrackingService funnelTrackingService,
                             ConversationService conversationService) {
        this.tenantService = tenantService;
        this.leadRepository = leadRepository;
        this.chatLogRepository = chatLogRepository;
        this.funnelEventRepository = funnelEventRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.conversationService = conversationService;
    }

    @GetMapping("/leads/{tenantCode}")
    public Map<String, Object> leads(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            Map<String, Object> row = new LinkedHashMap<String, Object>(LeadViews.lead(lead));
            BookingRequest booking = conversationService.latestBooking(tenant, lead.getWaUser());
            if (booking != null) {
                row.put("booking", LeadViews.booking(booking));
            }
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("leads", rows);
        return out;
    }

    @GetMapping("/dashboard/{tenantCode}")
    public Map<String, Object> dashboard(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        List<ChatLog> chats = chatLogRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("leadCount", leads.size());
        out.put("aiActions", chats.size());
        out.put("revenue", 0);
        out.put("funnel", funnelTrackingService.summary(tenant.getId(), tenant.getLocale()));
        out.put("activity", activity(chats, funnelEventRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())));
        return out;
    }

    @GetMapping("/analytics/{tenantCode}")
    public Map<String, Object> analytics(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        Map<String, Object> out = dashboard(tenantCode);
        out.put("impressions", 0);
        out.put("clicks", 0);
        out.put("note", "Ad impressions and clicks stay 0 until an ad account is connected.");
        return out;
    }

    @GetMapping("/child/{tenantCode}")
    public Map<String, Object> child(@PathVariable String tenantCode) {
        return childView(tenantService.requireByCode(tenantCode));
    }

    @PostMapping("/child/{tenantCode}")
    public Map<String, Object> saveChild(@PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        if (body.get("persona") != null) {
            tenant.setPersonaPrompt(body.get("persona"));
        }
        if (body.get("qualify") != null) {
            tenant.setSkillQualify(Boolean.parseBoolean(body.get("qualify")));
        }
        if (body.get("book") != null) {
            tenant.setSkillBook(Boolean.parseBoolean(body.get("book")));
        }
        if (body.get("followUp") != null) {
            tenant.setSkillFollowUp(Boolean.parseBoolean(body.get("followUp")));
        }
        if (body.get("handoff") != null) {
            tenant.setSkillHandoff(Boolean.parseBoolean(body.get("handoff")));
        }
        if (body.get("voiceCold") != null) {
            tenant.setVoiceCold(Boolean.parseBoolean(body.get("voiceCold")));
        }
        if (body.get("voicePostTreatment") != null) {
            tenant.setVoicePostTreatment(Boolean.parseBoolean(body.get("voicePostTreatment")));
        }
        if (body.get("voiceWinBack") != null) {
            tenant.setVoiceWinBack(Boolean.parseBoolean(body.get("voiceWinBack")));
        }
        if (body.containsKey("receptionistWhatsapp")) {
            String raw = body.get("receptionistWhatsapp");
            tenant.setReceptionistWhatsapp(raw == null || raw.trim().isEmpty() ? null : raw.trim());
        }
        return childView(tenantService.save(tenant));
    }

    private Map<String, Object> childView(Tenant tenant) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("name", tenant.getName());
        out.put("persona", tenant.getPersonaPrompt());
        out.put("qualify", tenant.isSkillQualify());
        out.put("book", tenant.isSkillBook());
        out.put("followUp", tenant.isSkillFollowUp());
        out.put("handoff", tenant.isSkillHandoff());
        out.put("voiceCold", tenant.isVoiceCold());
        out.put("voicePostTreatment", tenant.isVoicePostTreatment());
        out.put("voiceWinBack", tenant.isVoiceWinBack());
        out.put("receptionistWhatsapp", tenant.getReceptionistWhatsapp());
        out.put("voiceKeyStored", Boolean.FALSE);
        out.put("voiceNote", "No voice provider key is stored. A call is not sent.");
        return out;
    }

    private List<Map<String, Object>> activity(List<ChatLog> chats, List<FunnelEvent> events) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int n = 0;
        for (ChatLog chat : chats) {
            if (n >= 8) {
                break;
            }
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("type", "chat");
            row.put("at", chat.getCreatedAt());
            row.put("who", chat.getWaUser());
            row.put("text", chat.getQuestion());
            rows.add(row);
            n++;
        }
        for (FunnelEvent event : events) {
            if (n >= 12) {
                break;
            }
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("type", event.getStep().name());
            row.put("at", event.getCreatedAt());
            row.put("who", event.getWaUser());
            row.put("text", event.getUtmCampaign());
            rows.add(row);
            n++;
        }
        return rows;
    }
}
