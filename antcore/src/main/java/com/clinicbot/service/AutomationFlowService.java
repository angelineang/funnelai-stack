package com.clinicbot.service;

import com.clinicbot.domain.AutomationFlow;
import com.clinicbot.domain.AutomationFlowRun;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.AutomationFlowRepository;
import com.clinicbot.repository.AutomationFlowRunRepository;
import com.clinicbot.repository.LeadRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Chat keyword flows (P1a): keyword trigger on an inbound chat message runs
 * ordered steps — reply, ask booking (team-confirm-first, never auto-confirm),
 * handover, tag, create lead.
 *
 * Safety: tenant-scoped queries only; disabled flows never run; a provider
 * message id runs at most once (webhook-retry dedupe); the same flow will not
 * re-fire for the same customer inside the cooldown window (loop guard);
 * HANDOVER is a stop condition — later steps do not run and the chat is held
 * for staff, so the flow cannot trigger again until staff hands back.
 */
@Service
public class AutomationFlowService {

    private static final Logger log = LoggerFactory.getLogger(AutomationFlowService.class);
    static final int MAX_STEPS = 10;
    static final long COOLDOWN_SECONDS = 60;

    private final AutomationFlowRepository flowRepo;
    private final AutomationFlowRunRepository runRepo;
    private final LeadRepository leadRepo;
    private final ConversationService conversationService;
    private final ObjectMapper mapper = new ObjectMapper();

    public AutomationFlowService(AutomationFlowRepository flowRepo,
                                 AutomationFlowRunRepository runRepo,
                                 LeadRepository leadRepo,
                                 ConversationService conversationService) {
        this.flowRepo = flowRepo;
        this.runRepo = runRepo;
        this.leadRepo = leadRepo;
        this.conversationService = conversationService;
    }

    /** Result of a flow that fired; reply may be empty (silent tag/lead steps). */
    public static class Outcome {
        public final String reply;
        public final boolean handover;

        Outcome(String reply, boolean handover) {
            this.reply = reply;
            this.handover = handover;
        }
    }

    // --- CRUD (portal) ---

    public Map<String, Object> overview(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> flows = new ArrayList<Map<String, Object>>();
        for (AutomationFlow flow : flowRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            flows.add(flowView(flow));
        }
        out.put("flows", flows);
        List<Map<String, Object>> runs = new ArrayList<Map<String, Object>>();
        for (AutomationFlowRun run : runRepo.findTop50ByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            runs.add(runView(run));
        }
        out.put("flowRuns", runs);
        out.put("flowRunTotal", runRepo.countByTenantId(tenant.getId()));
        return out;
    }

    public Map<String, Object> createFlow(Tenant tenant, Map<String, Object> body) {
        AutomationFlow flow = new AutomationFlow();
        flow.setTenantId(tenant.getId());
        apply(flow, body);
        flow.setCreatedAt(Instant.now());
        flow.setUpdatedAt(Instant.now());
        return flowView(flowRepo.save(flow));
    }

    public Map<String, Object> updateFlow(Tenant tenant, Long flowId, Map<String, Object> body) {
        AutomationFlow flow = requireFlow(tenant, flowId);
        apply(flow, body);
        flow.setUpdatedAt(Instant.now());
        return flowView(flowRepo.save(flow));
    }

    public Map<String, Object> setEnabled(Tenant tenant, Long flowId, boolean enabled) {
        AutomationFlow flow = requireFlow(tenant, flowId);
        flow.setEnabled(enabled);
        flow.setUpdatedAt(Instant.now());
        return flowView(flowRepo.save(flow));
    }

    public void deleteFlow(Tenant tenant, Long flowId) {
        flowRepo.delete(requireFlow(tenant, flowId));
    }

    private AutomationFlow requireFlow(Tenant tenant, Long flowId) {
        return flowRepo.findByIdAndTenantId(flowId, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Flow not found"));
    }

    private void apply(AutomationFlow flow, Map<String, Object> body) {
        if (body == null) {
            throw new IllegalArgumentException("Flow details are required");
        }
        String name = str(body.get("name"));
        String keyword = str(body.get("keyword"));
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Give the flow a name");
        }
        if (keyword.isEmpty()) {
            throw new IllegalArgumentException("Add a trigger keyword");
        }
        flow.setName(clip(name, 255));
        flow.setKeyword(clip(keyword, 128));
        flow.setChannel(normalizeChannel(str(body.get("channel"))));
        flow.setMatchType(normalizeMatchType(str(body.get("matchType"))));
        flow.setStepsJson(validateStepsJson(body.get("steps")));
        Object enabled = body.get("enabled");
        flow.setEnabled(enabled == null ? Boolean.TRUE : Boolean.valueOf(String.valueOf(enabled)));
    }

    static String normalizeChannel(String raw) {
        String c = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (AutomationFlow.CHANNEL_WHATSAPP.equals(c) || AutomationFlow.CHANNEL_FACEBOOK.equals(c)
                || AutomationFlow.CHANNEL_INSTAGRAM.equals(c)) {
            return c;
        }
        return AutomationFlow.CHANNEL_ANY;
    }

    static String normalizeMatchType(String raw) {
        String m = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (AutomationFlow.MATCH_EXACT.equals(m) || AutomationFlow.MATCH_STARTS_WITH.equals(m)) {
            return m;
        }
        return AutomationFlow.MATCH_CONTAINS;
    }

    /** Validate + canonicalize the steps list; returns stored JSON. */
    String validateStepsJson(Object rawSteps) {
        List<Map<String, Object>> steps = parseStepsObject(rawSteps);
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("Add at least one step");
        }
        if (steps.size() > MAX_STEPS) {
            throw new IllegalArgumentException("A flow can have at most " + MAX_STEPS + " steps");
        }
        List<Map<String, Object>> clean = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> step : steps) {
            String type = str(step.get("type")).toUpperCase(Locale.ROOT);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("type", type);
            if (AutomationFlow.STEP_REPLY.equals(type) || AutomationFlow.STEP_ASK_BOOKING.equals(type)) {
                String text = str(step.get("text"));
                if (AutomationFlow.STEP_REPLY.equals(type) && text.isEmpty()) {
                    throw new IllegalArgumentException("A reply step needs message text");
                }
                out.put("text", clip(text, 2000));
            } else if (AutomationFlow.STEP_TAG.equals(type)) {
                String tag = str(step.get("tag")).replace(",", " ").trim();
                if (tag.isEmpty()) {
                    throw new IllegalArgumentException("A tag step needs a tag name");
                }
                out.put("tag", clip(tag, 64));
            } else if (AutomationFlow.STEP_HANDOVER.equals(type)
                    || AutomationFlow.STEP_CREATE_LEAD.equals(type)) {
                // no extra fields
            } else {
                throw new IllegalArgumentException("Unknown step type: " + type);
            }
            clean.add(out);
        }
        try {
            return mapper.writeValueAsString(clean);
        } catch (Exception e) {
            throw new IllegalArgumentException("Steps could not be saved");
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseStepsObject(Object raw) {
        if (raw instanceof List) {
            List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
            for (Object item : (List<Object>) raw) {
                if (item instanceof Map) {
                    out.add((Map<String, Object>) item);
                }
            }
            return out;
        }
        return new ArrayList<Map<String, Object>>();
    }

    List<Map<String, Object>> parseSteps(String stepsJson) {
        if (stepsJson == null || stepsJson.trim().isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        try {
            return mapper.readValue(stepsJson, new TypeReference<List<Map<String, Object>>>() { });
        } catch (Exception e) {
            log.warn("Automation flow steps unreadable: {}", e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    // --- Matching ---

    static boolean keywordMatches(String matchType, String keyword, String text) {
        if (keyword == null || keyword.trim().isEmpty() || text == null) {
            return false;
        }
        String k = keyword.trim().toLowerCase(Locale.ROOT);
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (AutomationFlow.MATCH_EXACT.equals(matchType)) {
            return stripPunctuation(t).equals(stripPunctuation(k));
        }
        if (AutomationFlow.MATCH_STARTS_WITH.equals(matchType)) {
            return t.startsWith(k);
        }
        return t.contains(k);
    }

    private static String stripPunctuation(String s) {
        return s.replaceAll("[\\p{Punct}\\s]+", " ").trim();
    }

    static boolean channelMatches(String flowChannel, String inboundChannel) {
        if (flowChannel == null || AutomationFlow.CHANNEL_ANY.equals(flowChannel)) {
            return true;
        }
        String inbound = ChannelRouting.normalize(inboundChannel);
        return inbound != null && flowChannel.equalsIgnoreCase(inbound);
    }

    // --- Execution (inbound chat path) ---

    /**
     * Try enabled flows for this tenant against one inbound message.
     * Returns null when nothing fired (normal bot reply continues).
     * Never throws into the inbound path.
     */
    public Outcome tryRun(Tenant tenant, Lead lead, String userId, String text, String channel,
                          String replyLocale, String externalMessageId) {
        try {
            if (tenant == null || text == null || text.trim().isEmpty()) {
                return null;
            }
            // Webhook retry of a message that already ran a flow: never twice.
            if (externalMessageId != null && !externalMessageId.trim().isEmpty()
                    && runRepo.existsByTenantIdAndExternalMessageId(tenant.getId(), externalMessageId.trim())) {
                return null;
            }
            for (AutomationFlow flow : flowRepo.findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(tenant.getId())) {
                if (!channelMatches(flow.getChannel(), channel)
                        || !keywordMatches(flow.getMatchType(), flow.getKeyword(), text)) {
                    continue;
                }
                // Loop guard: same flow + same customer inside the cooldown.
                if (flow.getId() != null && runRepo.existsByFlowIdAndUserIdAndCreatedAtAfter(
                        flow.getId(), userId, Instant.now().minus(COOLDOWN_SECONDS, ChronoUnit.SECONDS))) {
                    return null;
                }
                return execute(tenant, flow, lead, userId, text, channel, replyLocale, externalMessageId);
            }
            return null;
        } catch (RuntimeException e) {
            log.warn("Automation flow check failed for tenant {}: {}",
                    tenant == null ? null : tenant.getCode(), e.getMessage());
            return null;
        }
    }

    private Outcome execute(Tenant tenant, AutomationFlow flow, Lead lead, String userId, String text,
                            String channel, String replyLocale, String externalMessageId) {
        AutomationFlowRun run = new AutomationFlowRun();
        run.setTenantId(tenant.getId());
        run.setFlowId(flow.getId());
        run.setFlowName(flow.getName());
        run.setChannel(ChannelRouting.normalize(channel));
        run.setUserId(clip(userId, 512));
        run.setLeadId(lead == null ? null : lead.getId());
        run.setExternalMessageId(externalMessageId == null || externalMessageId.trim().isEmpty()
                ? null : clip(externalMessageId.trim(), 512));
        run.setMessageText(clip(text, 2000));
        run.setMatchedKeyword(flow.getKeyword());
        run.setCreatedAt(Instant.now());

        List<String> replies = new ArrayList<String>();
        List<String> actions = new ArrayList<String>();
        boolean handover = false;
        try {
            for (Map<String, Object> step : parseSteps(flow.getStepsJson())) {
                String type = str(step.get("type")).toUpperCase(Locale.ROOT);
                if (AutomationFlow.STEP_REPLY.equals(type)) {
                    String rendered = render(str(step.get("text")), lead, flow.getKeyword());
                    if (!rendered.isEmpty()) {
                        replies.add(rendered);
                    }
                    actions.add("REPLY");
                } else if (AutomationFlow.STEP_ASK_BOOKING.equals(type)) {
                    // Team-confirm-first: ask for details, never promise/confirm a slot.
                    String custom = render(str(step.get("text")), lead, flow.getKeyword());
                    replies.add(custom.isEmpty() ? bookingAskLine(replyLocale) : custom);
                    actions.add("ASK_BOOKING");
                } else if (AutomationFlow.STEP_TAG.equals(type)) {
                    String tag = str(step.get("tag"));
                    if (lead != null && !tag.isEmpty()) {
                        lead.setCrmTags(mergeTag(lead.getCrmTags(), tag));
                        leadRepo.save(lead);
                    }
                    actions.add("TAG:" + tag);
                } else if (AutomationFlow.STEP_CREATE_LEAD.equals(type)) {
                    // The inbound lead row already exists (touchLead); make sure
                    // it is kept as a CRM lead with its source noted.
                    if (lead != null) {
                        if (lead.getReferralSource() == null || lead.getReferralSource().trim().isEmpty()) {
                            lead.setReferralSource(clip("flow:" + flow.getName(), 128));
                        }
                        leadRepo.save(lead);
                    }
                    actions.add("CREATE_LEAD");
                } else if (AutomationFlow.STEP_HANDOVER.equals(type)) {
                    actions.add("HANDOVER");
                    handover = true;
                    break; // stop condition: nothing after handover runs
                }
            }
            if (handover && lead != null) {
                conversationService.markHandover(tenant, lead, "flow:" + flow.getName());
                conversationService.notifyStaff(tenant,
                        "Flow \"" + flow.getName() + "\" handed over chat from " + userId
                                + " on " + tenant.getCode() + ". Message: " + clip(text, 200));
                if (replies.isEmpty()) {
                    replies.add(handoverLine(replyLocale));
                }
            }
            run.setStatus(handover ? AutomationFlowRun.STOPPED_HANDOVER : AutomationFlowRun.COMPLETED);
        } catch (RuntimeException e) {
            run.setStatus(AutomationFlowRun.FAILED);
            run.setErrorMessage(clip(String.valueOf(e.getMessage()), 1000));
            log.warn("Automation flow {} failed: {}", flow.getId(), e.getMessage());
        }
        run.setActionsSummary(join(actions));
        try {
            runRepo.save(run);
        } catch (RuntimeException e) {
            // Unique external-message constraint raced us: the other run won.
            log.warn("Automation flow run not saved (dedupe): {}", e.getMessage());
            return null;
        }
        if (AutomationFlowRun.FAILED.equals(run.getStatus()) && replies.isEmpty() && !handover) {
            return null; // fall back to the normal bot reply
        }
        return new Outcome(joinReplies(replies), handover);
    }

    static String bookingAskLine(String locale) {
        if ("ms".equals(locale)) {
            return "Boleh saya bantu buat tempahan? Beritahu tarikh dan masa pilihan anda, "
                    + "dan pasukan kami akan sahkan slot itu untuk anda.";
        }
        if ("zh".equals(locale)) {
            return "需要我帮您预约吗？请告诉我您希望的日期和时间，我们的团队会为您确认时段。";
        }
        return "Would you like to book? Tell me your preferred date and time, "
                + "and our team will confirm the slot for you.";
    }

    static String handoverLine(String locale) {
        if ("ms".equals(locale)) {
            return "Terima kasih — saya sambungkan anda dengan pasukan kami. Mereka akan membalas di sini sebentar lagi.";
        }
        if ("zh".equals(locale)) {
            return "谢谢您——我来为您转接我们的团队，他们很快会在这里回复您。";
        }
        return "Thanks — I'm connecting you with our team. They'll reply here shortly.";
    }

    static String render(String template, Lead lead, String keyword) {
        if (template == null) {
            return "";
        }
        String name = lead != null && lead.getName() != null && !lead.getName().trim().isEmpty()
                ? lead.getName().trim().split("\\s+")[0] : "";
        return template.replace("{name}", name)
                .replace("{keyword}", keyword == null ? "" : keyword)
                .trim();
    }

    static String mergeTag(String existingCsv, String tag) {
        List<String> tags = new ArrayList<String>();
        if (existingCsv != null) {
            for (String t : existingCsv.split(",")) {
                String clean = t.trim();
                if (!clean.isEmpty() && !tags.contains(clean)) {
                    tags.add(clean);
                }
            }
        }
        if (!tags.contains(tag)) {
            tags.add(tag);
        }
        return clip(join(tags), 500);
    }

    // --- Test preview (sample only, nothing sent / saved) ---

    public Map<String, Object> simulate(Tenant tenant, Map<String, Object> body) {
        String text = body == null ? "" : str(body.get("text"));
        String channel = body == null ? "" : str(body.get("channel"));
        List<Map<String, Object>> results = new ArrayList<Map<String, Object>>();
        boolean anyFire = false;
        for (AutomationFlow flow : flowRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            boolean enabled = Boolean.TRUE.equals(flow.getEnabled());
            boolean matched = channelMatches(flow.getChannel(), channel.isEmpty() ? null : channel)
                    && keywordMatches(flow.getMatchType(), flow.getKeyword(), text);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("flowId", flow.getId());
            row.put("flowName", flow.getName());
            row.put("enabled", enabled);
            row.put("matched", matched);
            row.put("wouldFire", enabled && matched && !anyFire);
            if (enabled && matched) {
                if (!anyFire) {
                    row.put("previewReply", previewReply(flow));
                    anyFire = true;
                }
            }
            results.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sample", Boolean.TRUE);
        out.put("wouldFire", anyFire);
        out.put("results", results);
        return out;
    }

    private String previewReply(AutomationFlow flow) {
        List<String> replies = new ArrayList<String>();
        for (Map<String, Object> step : parseSteps(flow.getStepsJson())) {
            String type = str(step.get("type")).toUpperCase(Locale.ROOT);
            if (AutomationFlow.STEP_REPLY.equals(type)) {
                replies.add(render(str(step.get("text")), null, flow.getKeyword())
                        .replace("{name}", "Aina"));
            } else if (AutomationFlow.STEP_ASK_BOOKING.equals(type)) {
                String custom = str(step.get("text"));
                replies.add(custom.isEmpty() ? bookingAskLine("en") : custom);
            } else if (AutomationFlow.STEP_HANDOVER.equals(type)) {
                if (replies.isEmpty()) {
                    replies.add(handoverLine("en"));
                }
                break;
            }
        }
        return joinReplies(replies);
    }

    // --- Views / helpers ---

    Map<String, Object> flowView(AutomationFlow flow) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", flow.getId());
        out.put("name", flow.getName());
        out.put("channel", flow.getChannel() == null ? AutomationFlow.CHANNEL_ANY : flow.getChannel());
        out.put("keyword", flow.getKeyword());
        out.put("matchType", flow.getMatchType() == null ? AutomationFlow.MATCH_CONTAINS : flow.getMatchType());
        out.put("steps", parseSteps(flow.getStepsJson()));
        out.put("enabled", Boolean.TRUE.equals(flow.getEnabled()));
        out.put("createdAt", flow.getCreatedAt() == null ? null : flow.getCreatedAt().toString());
        out.put("updatedAt", flow.getUpdatedAt() == null ? null : flow.getUpdatedAt().toString());
        return out;
    }

    Map<String, Object> runView(AutomationFlowRun run) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", run.getId());
        out.put("flowId", run.getFlowId());
        out.put("flowName", run.getFlowName());
        out.put("channel", run.getChannel());
        out.put("userId", run.getUserId());
        out.put("messageText", run.getMessageText());
        out.put("matchedKeyword", run.getMatchedKeyword());
        out.put("status", run.getStatus());
        out.put("actionsSummary", run.getActionsSummary());
        out.put("errorMessage", run.getErrorMessage());
        out.put("createdAt", run.getCreatedAt() == null ? null : run.getCreatedAt().toString());
        return out;
    }

    static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(part);
        }
        return sb.toString();
    }

    private static String joinReplies(List<String> replies) {
        StringBuilder sb = new StringBuilder();
        for (String reply : replies) {
            if (reply == null || reply.trim().isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append(reply.trim());
        }
        return sb.toString();
    }

    static final List<String> STEP_TYPES = Arrays.asList(
            AutomationFlow.STEP_REPLY, AutomationFlow.STEP_ASK_BOOKING,
            AutomationFlow.STEP_HANDOVER, AutomationFlow.STEP_TAG, AutomationFlow.STEP_CREATE_LEAD);
}
