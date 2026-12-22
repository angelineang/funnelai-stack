package com.clinicbot.service;

import com.clinicbot.config.SupportProperties;
import com.clinicbot.domain.AiEngineAuditLog;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PlatformAuditLog;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.SupportTicket;
import com.clinicbot.domain.SupportTicketMessage;
import com.clinicbot.domain.TelemetryLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.AiEngineAuditLogRepository;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PlatformAuditLogRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.SupportTicketMessageRepository;
import com.clinicbot.repository.SupportTicketRepository;
import com.clinicbot.repository.TelemetryLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Support tickets with plan/priority SLA timers, tenant data export (CSV/JSON,
 * IC and secrets never included), merged audit-log viewer and backup status.
 */
@Service
public class SupportService {

    private static final Logger log = LoggerFactory.getLogger(SupportService.class);
    public static final List<String> PRIORITIES = Arrays.asList("urgent", "high", "normal", "low");
    public static final List<String> CATEGORIES = Arrays.asList(
            "general", "channels", "bookings", "campaigns", "payments", "billing", "widget", "account", "bug");
    public static final List<String> STATUSES = Arrays.asList(
            SupportTicket.OPEN, SupportTicket.IN_PROGRESS, SupportTicket.WAITING_CUSTOMER,
            SupportTicket.RESOLVED, SupportTicket.CLOSED);
    static final int EXPORT_CAP = 10000;

    private final SupportTicketRepository ticketRepository;
    private final SupportTicketMessageRepository messageRepository;
    private final PlatformAuditLogRepository auditRepository;
    private final AiEngineAuditLogRepository aiAuditRepository;
    private final TelemetryLogRepository telemetryRepository;
    private final LeadRepository leadRepository;
    private final BookingRequestRepository bookingRepository;
    private final ChatLogRepository chatRepository;
    private final KnowledgeDocumentRepository knowledgeRepository;
    private final PromotionRepository promotionRepository;
    private final CustomerPaymentRepository paymentRepository;
    private final SupportProperties properties;
    private final ObjectMapper json = new ObjectMapper();

    public SupportService(SupportTicketRepository ticketRepository,
                          SupportTicketMessageRepository messageRepository,
                          PlatformAuditLogRepository auditRepository,
                          AiEngineAuditLogRepository aiAuditRepository,
                          TelemetryLogRepository telemetryRepository,
                          LeadRepository leadRepository,
                          BookingRequestRepository bookingRepository,
                          ChatLogRepository chatRepository,
                          KnowledgeDocumentRepository knowledgeRepository,
                          PromotionRepository promotionRepository,
                          CustomerPaymentRepository paymentRepository,
                          SupportProperties properties) {
        this.ticketRepository = ticketRepository;
        this.messageRepository = messageRepository;
        this.auditRepository = auditRepository;
        this.aiAuditRepository = aiAuditRepository;
        this.telemetryRepository = telemetryRepository;
        this.leadRepository = leadRepository;
        this.bookingRepository = bookingRepository;
        this.chatRepository = chatRepository;
        this.knowledgeRepository = knowledgeRepository;
        this.promotionRepository = promotionRepository;
        this.paymentRepository = paymentRepository;
        this.properties = properties;
    }

    // ---------- SLA plans ----------

    static String planOf(Tenant tenant) {
        return tenant == null ? "sprout" : Tenant.colonyOrDefault(tenant.getColony());
    }

    /** First-response target hours by plan + priority. */
    static double responseHours(String plan, String priority) {
        String p = StatusService.oneOf(priority, PRIORITIES, "normal");
        if ("urgent".equals(p)) return pick(plan, 8, 4, 1, 0.5);
        if ("high".equals(p)) return pick(plan, 24, 8, 4, 2);
        if ("low".equals(p)) return pick(plan, 72, 48, 24, 8);
        return pick(plan, 48, 24, 8, 4);
    }

    /** Resolution target hours by plan + priority. */
    static double resolutionHours(String plan, String priority) {
        String p = StatusService.oneOf(priority, PRIORITIES, "normal");
        if ("urgent".equals(p)) return pick(plan, 72, 48, 24, 8);
        if ("high".equals(p)) return pick(plan, 168, 96, 48, 24);
        if ("low".equals(p)) return pick(plan, 336, 168, 120, 72);
        return pick(plan, 240, 120, 72, 48);
    }

    private static double pick(String plan, double free, double sprout, double grove, double canopy) {
        if ("free".equals(plan)) return free;
        if ("grove".equals(plan)) return grove;
        if ("canopy".equals(plan)) return canopy;
        return sprout;
    }

    public Map<String, Object> slaPlans(String currentPlan) {
        List<Map<String, Object>> plans = new ArrayList<Map<String, Object>>();
        plans.add(planView("free", "Free", "Best effort", 99.0, "Help centre + community"));
        plans.add(planView("sprout", "Sprout", "Mon–Fri 9am–6pm MYT", 99.5, "In-portal tickets"));
        plans.add(planView("grove", "Grove", "Mon–Sat 9am–9pm MYT", 99.9, "In-portal tickets, priority queue"));
        plans.add(planView("canopy", "Agency / Canopy", "24/7 for urgent", 99.95, "Priority queue + named contact"));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("currentPlan", currentPlan);
        out.put("plans", plans);
        out.put("supportEmail", properties.getSupportEmail());
        return out;
    }

    private Map<String, Object> planView(String id, String name, String hours, double uptime, String channel) {
        Map<String, Object> plan = new LinkedHashMap<String, Object>();
        plan.put("id", id);
        plan.put("name", name);
        plan.put("supportHours", hours);
        plan.put("uptimeTargetPct", Double.valueOf(uptime));
        plan.put("channel", channel);
        Map<String, Object> targets = new LinkedHashMap<String, Object>();
        for (String priority : PRIORITIES) {
            Map<String, Object> t = new LinkedHashMap<String, Object>();
            t.put("responseHours", Double.valueOf(responseHours(id, priority)));
            t.put("resolutionHours", Double.valueOf(resolutionHours(id, priority)));
            targets.put(priority, t);
        }
        plan.put("targets", targets);
        return plan;
    }

    // ---------- Tickets ----------

    @Transactional
    public Map<String, Object> createTicket(Tenant tenant, String actor, Map<String, Object> body) {
        String subject = StatusService.required(body, "subject", 200);
        String message = StatusService.required(body, "message", 5000);
        String priority = StatusService.oneOf(StatusService.str(body.get("priority")), PRIORITIES, "normal");
        String category = StatusService.oneOf(StatusService.str(body.get("category")), CATEGORIES, "general");
        String plan = planOf(tenant);
        Instant now = Instant.now();
        SupportTicket ticket = new SupportTicket();
        ticket.setTenantId(tenant.getId());
        ticket.setTenantCode(tenant.getCode());
        ticket.setCreatedBy(actor);
        ticket.setSubject(subject);
        ticket.setCategory(category);
        ticket.setPriority(priority);
        ticket.setPlan(plan);
        ticket.setStatus(SupportTicket.OPEN);
        ticket.setFirstResponseDueAt(now.plus((long) (responseHours(plan, priority) * 60), ChronoUnit.MINUTES));
        ticket.setResolutionDueAt(now.plus((long) (resolutionHours(plan, priority) * 60), ChronoUnit.MINUTES));
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);
        ticket = ticketRepository.save(ticket);
        addMessage(ticket.getId(), actor, "customer", message);
        audit(tenant, actor, "SUPPORT_TICKET_CREATE", "ticket:" + ticket.getId(),
                category + "/" + priority + " " + subject);
        return ticketView(ticket, true);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listTickets(Tenant tenant, boolean admin, String statusFilter) {
        List<SupportTicket> rows = admin
                ? ticketRepository.findAllByOrderByCreatedAtDesc()
                : ticketRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (SupportTicket ticket : rows) {
            if (statusFilter != null && !statusFilter.trim().isEmpty()
                    && !ticket.getStatus().equalsIgnoreCase(statusFilter.trim())) {
                continue;
            }
            out.add(ticketView(ticket, false));
            if (out.size() >= 200) break;
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> ticketDetail(Tenant tenant, boolean admin, Long id) {
        return ticketView(requireTicket(tenant, admin, id), true);
    }

    @Transactional
    public Map<String, Object> reply(Tenant tenant, boolean admin, String actor, Long id, Map<String, Object> body) {
        SupportTicket ticket = requireTicket(tenant, admin, id);
        String message = StatusService.required(body, "message", 5000);
        addMessage(ticket.getId(), actor, admin ? "support" : "customer", message);
        Instant now = Instant.now();
        if (admin && ticket.getFirstRespondedAt() == null) {
            ticket.setFirstRespondedAt(now);
        }
        if (admin && SupportTicket.OPEN.equals(ticket.getStatus())) {
            ticket.setStatus(SupportTicket.IN_PROGRESS);
        }
        if (!admin && (SupportTicket.RESOLVED.equals(ticket.getStatus())
                || SupportTicket.CLOSED.equals(ticket.getStatus())
                || SupportTicket.WAITING_CUSTOMER.equals(ticket.getStatus()))) {
            ticket.setStatus(SupportTicket.IN_PROGRESS);
            ticket.setResolvedAt(null);
        }
        ticket.setUpdatedAt(now);
        ticketRepository.save(ticket);
        audit(tenant, actor, admin ? "SUPPORT_TICKET_ADMIN_REPLY" : "SUPPORT_TICKET_REPLY",
                "ticket:" + ticket.getId(), null);
        return ticketView(ticket, true);
    }

    /** Admin: status / priority / assignee. Tenant: close or reopen own ticket. */
    @Transactional
    public Map<String, Object> updateTicket(Tenant tenant, boolean admin, String actor, Long id,
                                            Map<String, Object> body) {
        SupportTicket ticket = requireTicket(tenant, admin, id);
        if (body.get("status") != null) {
            String next = StatusService.str(body.get("status")).toUpperCase();
            if (!STATUSES.contains(next)) throw new IllegalArgumentException("Unknown ticket status.");
            if (!admin && !SupportTicket.CLOSED.equals(next) && !SupportTicket.OPEN.equals(next)) {
                throw new PortalForbiddenException("Only the support team can set that status.");
            }
            ticket.setStatus(next);
            if (SupportTicket.RESOLVED.equals(next) || SupportTicket.CLOSED.equals(next)) {
                if (ticket.getResolvedAt() == null) ticket.setResolvedAt(Instant.now());
            } else {
                ticket.setResolvedAt(null);
            }
        }
        if (admin && body.get("priority") != null) {
            ticket.setPriority(StatusService.oneOf(StatusService.str(body.get("priority")), PRIORITIES, ticket.getPriority()));
        }
        if (admin && body.get("assignee") != null) {
            String assignee = StatusService.str(body.get("assignee"));
            ticket.setAssignee(assignee.isEmpty() ? null : assignee.substring(0, Math.min(160, assignee.length())));
        }
        ticket.setUpdatedAt(Instant.now());
        ticketRepository.save(ticket);
        audit(tenant, actor, "SUPPORT_TICKET_UPDATE", "ticket:" + ticket.getId(),
                "status=" + ticket.getStatus() + " priority=" + ticket.getPriority());
        return ticketView(ticket, true);
    }

    private SupportTicket requireTicket(Tenant tenant, boolean admin, Long id) {
        if (id == null) throw new IllegalArgumentException("Ticket id is required.");
        if (admin) {
            return ticketRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Ticket not found."));
        }
        return ticketRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Ticket not found."));
    }

    private void addMessage(Long ticketId, String author, String role, String body) {
        SupportTicketMessage message = new SupportTicketMessage();
        message.setTicketId(ticketId);
        message.setAuthor(author);
        message.setAuthorRole(role);
        message.setBody(body.length() > 5000 ? body.substring(0, 5000) : body);
        messageRepository.save(message);
    }

    Map<String, Object> ticketView(SupportTicket ticket, boolean withMessages) {
        Instant now = Instant.now();
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", ticket.getId());
        view.put("tenantCode", ticket.getTenantCode());
        view.put("subject", ticket.getSubject());
        view.put("category", ticket.getCategory());
        view.put("priority", ticket.getPriority());
        view.put("status", ticket.getStatus());
        view.put("plan", ticket.getPlan());
        view.put("assignee", ticket.getAssignee());
        view.put("createdBy", ticket.getCreatedBy());
        view.put("createdAt", str(ticket.getCreatedAt()));
        view.put("updatedAt", str(ticket.getUpdatedAt()));
        view.put("firstResponseDueAt", str(ticket.getFirstResponseDueAt()));
        view.put("resolutionDueAt", str(ticket.getResolutionDueAt()));
        view.put("firstRespondedAt", str(ticket.getFirstRespondedAt()));
        view.put("resolvedAt", str(ticket.getResolvedAt()));
        view.put("responseSla", slaState(ticket.getFirstRespondedAt(), ticket.getFirstResponseDueAt(), now));
        boolean done = SupportTicket.RESOLVED.equals(ticket.getStatus()) || SupportTicket.CLOSED.equals(ticket.getStatus());
        view.put("resolutionSla", slaState(done ? ticket.getResolvedAt() : null, ticket.getResolutionDueAt(), now));
        if (withMessages) {
            List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();
            for (SupportTicketMessage message : messageRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId())) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("id", message.getId());
                m.put("author", message.getAuthor());
                m.put("authorRole", message.getAuthorRole());
                m.put("body", message.getBody());
                m.put("createdAt", str(message.getCreatedAt()));
                messages.add(m);
            }
            view.put("messages", messages);
        }
        return view;
    }

    /** met | breached | at_risk (due within 25% of window or 2h) | on_track, plus minutes left. */
    static Map<String, Object> slaState(Instant doneAt, Instant dueAt, Instant now) {
        Map<String, Object> state = new LinkedHashMap<String, Object>();
        if (dueAt == null) {
            state.put("state", "on_track");
            state.put("minutesLeft", null);
            return state;
        }
        Instant compare = doneAt != null ? doneAt : now;
        long minutesLeft = ChronoUnit.MINUTES.between(compare, dueAt);
        state.put("minutesLeft", Long.valueOf(minutesLeft));
        if (minutesLeft < 0) {
            state.put("state", "breached");
        } else if (doneAt != null) {
            state.put("state", "met");
        } else if (minutesLeft <= 120) {
            state.put("state", "at_risk");
        } else {
            state.put("state", "on_track");
        }
        return state;
    }

    // ---------- Audit ----------

    public void audit(Tenant tenant, String actor, String action, String target, String detail) {
        try {
            PlatformAuditLog row = new PlatformAuditLog();
            row.setTenantId(tenant == null ? null : tenant.getId());
            row.setTenantCode(tenant == null ? null : tenant.getCode());
            row.setActor(actor);
            row.setAction(action);
            row.setTarget(target);
            row.setDetail(detail == null ? null : detail.substring(0, Math.min(500, detail.length())));
            auditRepository.save(row);
        } catch (Exception ex) {
            log.warn("platform audit write failed: {}", ex.getClass().getSimpleName());
        }
    }

    /** Merged tenant audit: platform actions + AI-engine key/mode + telemetry actions. No IPs, no secrets. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> auditLog(Tenant tenant, String query, int limit) {
        int cap = Math.max(1, Math.min(500, limit));
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (PlatformAuditLog row : auditRepository.findByTenantIdOrderByCreatedAtDesc(
                tenant.getId(), PageRequest.of(0, cap))) {
            out.add(auditView("platform", row.getActor(), row.getAction(), row.getTarget(),
                    row.getDetail(), row.getCreatedAt()));
        }
        try {
            for (AiEngineAuditLog row : aiAuditRepository.findByTenantIdOrderByCreatedAtDesc(
                    tenant.getId(), PageRequest.of(0, cap))) {
                out.add(auditView("ai_engine", row.getActor(), row.getAction(),
                        row.getProvider(), row.getDetail(), row.getCreatedAt()));
            }
        } catch (Exception ex) {
            log.warn("ai audit read failed: {}", ex.getClass().getSimpleName());
        }
        try {
            for (TelemetryLog row : telemetryRepository.findByTenantIdOrderByCreatedAtDesc(
                    tenant.getId(), PageRequest.of(0, cap))) {
                String action = row.getAction() == null || row.getAction().trim().isEmpty()
                        ? row.getCategory() : row.getAction();
                out.add(auditView("telemetry", row.getActor(), action,
                        row.getModule(), row.getErrorReason(), row.getCreatedAt()));
            }
        } catch (Exception ex) {
            log.warn("telemetry audit read failed: {}", ex.getClass().getSimpleName());
        }
        String q = query == null ? "" : query.trim().toLowerCase();
        List<Map<String, Object>> filtered = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : out) {
            if (!q.isEmpty() && !String.valueOf(row).toLowerCase().contains(q)) continue;
            filtered.add(row);
        }
        Collections.sort(filtered, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return String.valueOf(b.get("createdAt")).compareTo(String.valueOf(a.get("createdAt")));
            }
        });
        return filtered.size() > cap ? filtered.subList(0, cap) : filtered;
    }

    private Map<String, Object> auditView(String source, String actor, String action, String target,
                                          String detail, Instant createdAt) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("source", source);
        view.put("actor", actor == null ? "" : actor);
        view.put("action", action == null ? "" : action);
        view.put("target", target == null ? "" : target);
        view.put("detail", detail == null ? "" : detail.substring(0, Math.min(300, detail.length())));
        view.put("createdAt", str(createdAt));
        return view;
    }

    // ---------- Data export ----------

    public static final List<String> DATASETS = Arrays.asList(
            "leads", "bookings", "chats", "knowledge", "promotions", "payments");

    @Transactional(readOnly = true)
    public Map<String, Object> exportCounts(Tenant tenant) {
        Map<String, Object> counts = new LinkedHashMap<String, Object>();
        counts.put("leads", Long.valueOf(leadRepository.countByTenantId(tenant.getId())));
        counts.put("bookings", Long.valueOf(bookingRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).size()));
        counts.put("chats", Long.valueOf(chatRepository.countByTenantId(tenant.getId())));
        counts.put("knowledge", Long.valueOf(knowledgeRepository.countByTenantId(tenant.getId())));
        counts.put("promotions", Long.valueOf(promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).size()));
        counts.put("payments", Long.valueOf(paymentRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).size()));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("counts", counts);
        out.put("capPerDataset", Integer.valueOf(EXPORT_CAP));
        out.put("excluded", "IC numbers, passwords, API keys, tokens and checkout links are never exported.");
        return out;
    }

    /** Rows for one dataset. IC / secrets / checkout URLs are excluded by construction. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> exportRows(Tenant tenant, String dataset) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if ("leads".equals(dataset)) {
            for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
                Map<String, Object> r = row("id", lead.getId(), "name", lead.getName(), "phone", lead.getPhone(),
                        "channel", lead.getChannel(), "status", lead.getStatus() == null ? null : lead.getStatus().name(),
                        "interest", lead.getInterestTreatment(), "campaign", lead.getCampaign(),
                        "preferredSlot", lead.getPreferredSlot(), "converted", Boolean.valueOf(lead.isConverted()),
                        "tags", lead.getCrmTags(), "createdAt", str(lead.getCreatedAt()),
                        "lastMessageAt", str(lead.getLastMessageAt()));
                rows.add(r);
                if (rows.size() >= EXPORT_CAP) break;
            }
        } else if ("bookings".equals(dataset)) {
            for (BookingRequest b : bookingRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                rows.add(row("id", b.getId(), "name", b.getName(), "phone", b.getPhone(),
                        "service", b.getTreatment(), "preferredDate", b.getPreferredDate(),
                        "preferredTime", b.getPreferredTime(), "slotStart", str(b.getSlotStart()),
                        "visitType", b.getVisitType(), "status", b.getStatus(),
                        "createdAt", str(b.getCreatedAt())));
                if (rows.size() >= EXPORT_CAP) break;
            }
        } else if ("chats".equals(dataset)) {
            for (ChatLog c : chatRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                rows.add(row("id", c.getId(), "customer", c.getWaUser(), "question", c.getQuestion(),
                        "answer", c.getAnswer(), "intent", c.getIntent(), "outcome", c.getOutcome(),
                        "deliveryStatus", c.getDeliveryStatus(), "createdAt", str(c.getCreatedAt())));
                if (rows.size() >= EXPORT_CAP) break;
            }
        } else if ("knowledge".equals(dataset)) {
            for (KnowledgeDocument k : knowledgeRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                rows.add(row("id", k.getId(), "title", k.getTitle(), "source", k.getSource(),
                        "fileName", k.getFileName(), "status", k.getStatus(),
                        "createdAt", str(k.getCreatedAt())));
                if (rows.size() >= EXPORT_CAP) break;
            }
        } else if ("promotions".equals(dataset)) {
            for (Promotion p : promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                rows.add(row("id", p.getId(), "title", p.getTitle(), "details", p.getDetails(),
                        "category", p.getCategory(),
                        "startsOn", p.getStartsOn() == null ? null : p.getStartsOn().toString(),
                        "endsOn", p.getEndsOn() == null ? null : p.getEndsOn().toString(),
                        "active", Boolean.valueOf(p.isActive()), "createdAt", str(p.getCreatedAt())));
                if (rows.size() >= EXPORT_CAP) break;
            }
        } else if ("payments".equals(dataset)) {
            for (CustomerPayment p : paymentRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                rows.add(row("id", p.getId(), "customerName", p.getCustomerName(), "title", p.getTitle(),
                        "kind", p.getKind(), "amountSen", Long.valueOf(p.getAmountSen()),
                        "refundedSen", Long.valueOf(p.getRefundedSen()), "currency", p.getCurrency(),
                        "status", p.getStatus(), "paidAt", str(p.getPaidAt()),
                        "createdAt", str(p.getCreatedAt())));
                if (rows.size() >= EXPORT_CAP) break;
            }
        } else {
            throw new IllegalArgumentException("Unknown dataset. Use one of " + DATASETS + " or all (JSON).");
        }
        return rows;
    }

    @Transactional
    public String exportJson(Tenant tenant, String actor, String dataset) {
        try {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("company", tenant.getCode());
            out.put("exportedAt", Instant.now().toString());
            out.put("exportedBy", actor);
            out.put("capPerDataset", Integer.valueOf(EXPORT_CAP));
            if ("all".equals(dataset)) {
                Map<String, Object> data = new LinkedHashMap<String, Object>();
                for (String name : DATASETS) data.put(name, exportRows(tenant, name));
                out.put("data", data);
            } else {
                out.put("dataset", dataset);
                out.put("rows", exportRows(tenant, dataset));
            }
            audit(tenant, actor, "DATA_EXPORT", dataset, "format=json");
            return json.writerWithDefaultPrettyPrinter().writeValueAsString(out);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Export failed: " + ex.getClass().getSimpleName());
        }
    }

    @Transactional
    public String exportCsv(Tenant tenant, String actor, String dataset) {
        List<Map<String, Object>> rows = exportRows(tenant, dataset);
        audit(tenant, actor, "DATA_EXPORT", dataset, "format=csv rows=" + rows.size());
        return toCsv(rows);
    }

    static String toCsv(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return "";
        List<String> headers = new ArrayList<String>(rows.get(0).keySet());
        StringBuilder out = new StringBuilder();
        out.append(joinCsv(headers)).append("\r\n");
        for (Map<String, Object> row : rows) {
            List<String> cells = new ArrayList<String>();
            for (String header : headers) {
                Object value = row.get(header);
                cells.add(value == null ? "" : String.valueOf(value));
            }
            out.append(joinCsv(cells)).append("\r\n");
        }
        return out.toString();
    }

    private static String joinCsv(List<String> cells) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) out.append(',');
            out.append(csvCell(cells.get(i)));
        }
        return out.toString();
    }

    /** Quote as needed and neutralise spreadsheet formula injection. */
    static String csvCell(String value) {
        String cell = value == null ? "" : value;
        String trimmed = cell.trim();
        if (!trimmed.isEmpty() && "=+-@\t\r".indexOf(trimmed.charAt(0)) >= 0) {
            cell = "'" + cell;
        }
        if (cell.contains(",") || cell.contains("\"") || cell.contains("\n") || cell.contains("\r")) {
            cell = "\"" + cell.replace("\"", "\"\"") + "\"";
        }
        return cell;
    }

    // ---------- Backup ----------

    @Transactional(readOnly = true)
    public Map<String, Object> backupStatus(Tenant tenant) {
        String schedule = properties.getBackupSchedule() == null ? "" : properties.getBackupSchedule().trim();
        String lastSuccess = properties.getBackupLastSuccessAt() == null ? "" : properties.getBackupLastSuccessAt().trim();
        String location = properties.getBackupLocation() == null ? "" : properties.getBackupLocation().trim();
        String lastExport = null;
        try {
            PlatformAuditLog row = auditRepository
                    .findFirstByTenantIdAndActionOrderByCreatedAtDesc(tenant.getId(), "DATA_EXPORT").orElse(null);
            if (row != null) lastExport = str(row.getCreatedAt());
        } catch (Exception ex) {
            log.warn("backup export read failed: {}", ex.getClass().getSimpleName());
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("automatedConfigured", Boolean.valueOf(!schedule.isEmpty()));
        out.put("schedule", schedule);
        out.put("lastSuccessAt", lastSuccess.isEmpty() ? null : lastSuccess);
        out.put("location", location);
        out.put("lastDataExportAt", lastExport);
        out.put("plan", planOf(tenant));
        out.put("instructions", Arrays.asList(
                "Database (on the ECS host, credentials from the server .env — never paste them in chat): pg_dump \"$DATABASE_URL\" -Fc -f antcore-$(date +%F).dump",
                "Or with Docker Compose: docker compose exec -T db pg_dump -U clinicbot -Fc clinicbot > antcore-$(date +%F).dump",
                "Copy the dump off the server (Alibaba OSS bucket or another region) and keep at least 7 daily + 4 weekly copies.",
                "Also back up the server .env and knowledge-file storage; a database dump alone cannot restore keys or uploaded files.",
                "Restore drill: createdb antcore_restore && pg_restore -d antcore_restore antcore-YYYY-MM-DD.dump, then point a staging app at it and sign in.",
                "After each successful job set BACKUP_SCHEDULE, BACKUP_LAST_SUCCESS_AT (ISO-8601) and BACKUP_LOCATION in the ECS .env so this page shows the truth.",
                "Tenant self-service: use Data export (CSV/JSON) above for leads, bookings, chats, knowledge, promotions and payments anytime."));
        return out;
    }

    private static Map<String, Object> row(Object... pairs) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            row.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return row;
    }

    static String str(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
