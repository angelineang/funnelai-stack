package com.clinicbot.service;

import com.clinicbot.domain.*;
import com.clinicbot.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class BranchService {
    private final BranchRepository branches;
    private final PortalUserBranchRepository assignments;
    private final PortalUserRepository users;
    private final CompanyChannelRepository channels;
    private final BookingRequestRepository bookings;
    private final ChatLogRepository chats;
    private final CustomerPaymentRepository payments;
    private final KnowledgeDocumentRepository documents;
    private final BookingResourceRepository resources;

    public BranchService(BranchRepository branches, PortalUserBranchRepository assignments,
                         PortalUserRepository users, CompanyChannelRepository channels,
                         BookingRequestRepository bookings, ChatLogRepository chats,
                         CustomerPaymentRepository payments, KnowledgeDocumentRepository documents,
                         BookingResourceRepository resources) {
        this.branches = branches; this.assignments = assignments; this.users = users;
        this.channels = channels; this.bookings = bookings; this.chats = chats;
        this.payments = payments; this.documents = documents; this.resources = resources;
    }

    @Transactional
    public Branch ensureDefault(Tenant tenant) {
        Optional<Branch> existing = branches.findFirstByTenantIdAndDefaultBranchTrue(tenant.getId());
        if (existing.isPresent()) return existing.get();
        Branch b = new Branch();
        b.setTenantId(tenant.getId());
        b.setName("HQ — " + tenant.getName());
        b.setCode("main");
        b.setArea("");
        b.setOpeningHours("");
        b.setWhatsapp(tenant.getMetaDisplayPhone());
        b.setDefaultBranch(true);
        b.setActive(true);
        return branches.save(b);
    }

    public List<Branch> visible(Tenant tenant, PortalUser actor, boolean admin) {
        ensureDefault(tenant);
        List<Branch> all = branches.findByTenantIdOrderByDefaultBranchDescNameAsc(tenant.getId());
        if (admin || actor == null) return all;
        List<PortalUserBranch> mine = assignments.findByUserId(actor.getId());
        if (mine.isEmpty()) return all;
        Set<Long> ids = mine.stream().map(PortalUserBranch::getBranchId).collect(Collectors.toSet());
        return all.stream().filter(b -> ids.contains(b.getId())).collect(Collectors.toList());
    }

    @Transactional
    public Branch save(Tenant tenant, Map<String, Object> body) {
        ensureDefault(tenant);
        String name = text(body.get("name"));
        if (name.isEmpty()) throw new IllegalArgumentException("Give the branch a name first");
        Branch b;
        Long id = longValue(body.get("id"));
        if (id != null) {
            b = branches.findByIdAndTenantId(id, tenant.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Branch not found"));
        } else {
            b = new Branch();
            b.setTenantId(tenant.getId());
            b.setCode(uniqueCode(tenant.getId(), name));
            b.setActive(true);
        }
        b.setName(name);
        b.setArea(text(body.get("area")));
        b.setOpeningHours(text(body.get("openingHours")));
        b.setWhatsapp(text(body.get("whatsapp")));
        if (body.containsKey("inheritKnowledgePricing")) b.setInheritKnowledgePricing(bool(body.get("inheritKnowledgePricing"), true));
        if (body.containsKey("active") && !b.isDefaultBranch()) b.setActive(bool(body.get("active"), true));
        return branches.save(b);
    }

    private String uniqueCode(Long tenantId, String name) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (base.isEmpty()) base = "branch";
        if (base.length() > 48) base = base.substring(0, 48);
        String code = base; int n = 2;
        while (branches.findByTenantIdAndCodeIgnoreCase(tenantId, code).isPresent()) code = base + "-" + (n++);
        return code;
    }

    @Transactional
    public void assignStaff(Tenant tenant, Long userId, List<Long> branchIds) {
        assignments.deleteByUserIdAndTenantId(userId, tenant.getId());
        if (branchIds == null) return;
        for (Long branchId : branchIds) {
            if (branches.findByIdAndTenantId(branchId, tenant.getId()).isPresent()) {
                PortalUserBranch row = new PortalUserBranch();
                row.setTenantId(tenant.getId()); row.setUserId(userId); row.setBranchId(branchId);
                assignments.save(row);
            }
        }
    }

    @Transactional
    public void toggleChannel(Tenant tenant, Long branchId, String key, boolean on) {
        Branch branch = branchId == null ? ensureDefault(tenant)
                : branches.findByIdAndTenantId(branchId, tenant.getId())
                        .orElseThrow(() -> new IllegalArgumentException("Branch not found"));
        if ("whatsapp".equals(key)) { branch.setWhatsappEnabled(on); branches.save(branch); return; }
        if ("widget".equals(key)) { branch.setWidgetEnabled(on); branches.save(branch); return; }
        for (CompanyChannel c : channels.findByTenantId(tenant.getId())) {
            if (key.equals(c.getPlatform()) && (c.getBranchId() == null || branch.getId().equals(c.getBranchId()))) {
                c.setActive(on); channels.save(c);
            }
        }
    }

    public Map<String, Object> overview(Tenant tenant, PortalUser actor, boolean admin, Long selectedId) {
        Branch def = ensureDefault(tenant);
        List<Branch> visible = visible(tenant, actor, admin);
        Branch selected = null;
        if (selectedId != null) {
            for (Branch b : visible) if (selectedId.equals(b.getId())) selected = b;
            if (selected == null) throw new IllegalArgumentException("Branch not found");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("companyName", tenant.getName());
        out.put("defaultBranchId", def.getId());
        out.put("canManage", admin);
        out.put("selectedBranchId", selected == null ? null : selected.getId());
        out.put("selectedName", selected == null ? "All branches" : selected.getName());
        List<Map<String, Object>> branchRows = new ArrayList<>();
        for (Branch b : visible) branchRows.add(branchRow(b));
        out.put("branches", branchRows);
        out.put("kpis", metrics(tenant, selected, def));
        out.put("staff", staffRows(tenant, selected, visible));
        out.put("channels", channelRows(tenant, selected, def));
        out.put("calendar", calendarRows(tenant, selected, def));
        long sharedDocs = documents.findByTenantId(tenant.getId()).stream().filter(d -> d.getBranchId() == null).count();
        final Long selectedIdFinal = selected == null ? null : selected.getId();
        long branchDocs = documents.findByTenantId(tenant.getId()).stream()
                .filter(d -> selectedIdFinal == null ? d.getBranchId() != null : selectedIdFinal.equals(d.getBranchId())).count();
        Map<String, Object> knowledge = new LinkedHashMap<>();
        knowledge.put("sharedDocuments", sharedDocs);
        knowledge.put("branchDocuments", branchDocs);
        knowledge.put("inheritKnowledgePricing", selected == null || selected.isInheritKnowledgePricing());
        out.put("knowledge", knowledge);
        List<Map<String, Object>> reports = new ArrayList<>();
        for (Branch b : visible) {
            Map<String, Object> m = metrics(tenant, b, def);
            m.put("branchId", b.getId()); m.put("name", b.getName());
            reports.add(m);
        }
        out.put("reports", reports);
        return out;
    }

    private Map<String, Object> branchRow(Branch b) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("id", b.getId()); r.put("name", b.getName()); r.put("code", b.getCode());
        r.put("area", b.getArea()); r.put("openingHours", b.getOpeningHours());
        r.put("whatsapp", b.getWhatsapp()); r.put("active", b.isActive());
        r.put("defaultBranch", b.isDefaultBranch());
        r.put("inheritKnowledgePricing", b.isInheritKnowledgePricing());
        return r;
    }

    private boolean inBranch(Long rowBranch, Branch selected, Branch def) {
        if (selected == null) return true;
        if (rowBranch == null) return selected.getId().equals(def.getId());
        return selected.getId().equals(rowBranch);
    }

    private Map<String, Object> metrics(Tenant tenant, Branch selected, Branch def) {
        long chatCount = chats.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).stream()
                .filter(c -> inBranch(c.getBranchId(), selected, def)).count();
        List<BookingRequest> bs = bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).stream()
                .filter(b -> inBranch(b.getBranchId(), selected, def)).collect(Collectors.toList());
        long confirmed = bs.stream().filter(b -> "CONFIRMED".equals(b.getStatus()) || "COMPLETED".equals(b.getStatus())).count();
        long noShow = bs.stream().filter(b -> "NO_SHOW".equals(b.getStatus())).count();
        long denom = confirmed + noShow;
        long revenueSen = payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).stream()
                .filter(p -> !p.isMock() && inBranch(p.getBranchId(), selected, def))
                .filter(p -> "PAID".equals(p.getStatus()) || "PARTIALLY_REFUNDED".equals(p.getStatus()) || "REFUNDED".equals(p.getStatus()))
                .mapToLong(p -> Math.max(0, p.getAmountSen() - p.getRefundedSen())).sum();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("chats", chatCount);
        m.put("bookingsConfirmed", confirmed);
        m.put("revenueRm", revenueSen / 100.0);
        m.put("noShowRate", denom == 0 ? null : Math.round(noShow * 1000.0 / denom) / 10.0);
        m.put("noShows", noShow);
        return m;
    }

    private List<Map<String, Object>> staffRows(Tenant tenant, Branch selected, List<Branch> visible) {
        Map<Long, String> branchNames = visible.stream().collect(Collectors.toMap(Branch::getId, Branch::getName));
        Map<Long, List<Long>> byUser = new HashMap<>();
        for (PortalUserBranch a : assignments.findByTenantId(tenant.getId()))
            byUser.computeIfAbsent(a.getUserId(), k -> new ArrayList<>()).add(a.getBranchId());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PortalUser u : users.findByTenant_Id(tenant.getId())) {
            List<Long> ids = byUser.getOrDefault(u.getId(), Collections.emptyList());
            if (selected != null && !ids.isEmpty() && !ids.contains(selected.getId())) continue;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("userId", u.getId());
            r.put("name", u.getDisplayName() != null && !u.getDisplayName().isEmpty() ? u.getDisplayName()
                    : u.getUsername() != null ? u.getUsername() : u.getEmail());
            r.put("branchIds", ids);
            r.put("branchesLabel", ids.isEmpty() ? "Floats all branches"
                    : ids.stream().map(id -> branchNames.getOrDefault(id, "Branch")).collect(Collectors.joining(" · ")));
            rows.add(r);
        }
        for (BookingResource res : resources.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (selected != null && res.getBranchId() != null && !selected.getId().equals(res.getBranchId())) continue;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("resourceId", res.getId()); r.put("name", res.getName());
            r.put("branchIds", res.getBranchId() == null ? Collections.emptyList() : Collections.singletonList(res.getBranchId()));
            r.put("branchesLabel", (res.getKind() == null ? "staff" : res.getKind()) + " · "
                    + (res.getBranchId() == null ? "Default branch" : branchNames.getOrDefault(res.getBranchId(), "Branch")));
            rows.add(r);
        }
        return rows;
    }

    private List<Map<String, Object>> channelRows(Tenant tenant, Branch selected, Branch def) {
        Branch scope = selected == null ? def : selected;
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Object> wa = new LinkedHashMap<>();
        wa.put("key", "whatsapp");
        wa.put("name", "WhatsApp " + (scope.getWhatsapp() != null && !scope.getWhatsapp().isEmpty() ? scope.getWhatsapp()
                : tenant.getMetaDisplayPhone() != null ? tenant.getMetaDisplayPhone() : ""));
        wa.put("detail", selected == null ? "Shared company number → bot asks branch"
                : scope.isDefaultBranch() ? "HQ line" : "Branch line");
        wa.put("on", scope.isWhatsappEnabled());
        rows.add(wa);
        for (CompanyChannel c : channels.findByTenantId(tenant.getId())) {
            if (selected != null && c.getBranchId() != null && !selected.getId().equals(c.getBranchId())) continue;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("key", c.getPlatform());
            r.put("name", platformName(c.getPlatform()) + (c.getAccountName() != null ? " · " + c.getAccountName() : ""));
            r.put("detail", c.getBranchId() == null ? "Shared Page, branch routing in chat" : "Branch channel");
            r.put("on", c.isActive());
            rows.add(r);
        }
        Map<String, Object> widget = new LinkedHashMap<>();
        widget.put("key", "widget"); widget.put("name", "Booking widget");
        widget.put("detail", "Branch picker on first step"); widget.put("on", scope.isWidgetEnabled());
        rows.add(widget);
        return rows;
    }

    private String platformName(String p) {
        if ("facebook".equals(p)) return "Facebook Page";
        if ("instagram".equals(p)) return "Instagram";
        if ("telegram".equals(p)) return "Telegram";
        return p == null ? "Channel" : p;
    }

    private List<Map<String, Object>> calendarRows(Tenant tenant, Branch selected, Branch def) {
        ZoneId zone = ZoneId.of("Asia/Kuala_Lumpur");
        LocalDate monday = LocalDate.now(zone).with(DayOfWeek.MONDAY);
        List<BookingRequest> bs = bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        List<Map<String, Object>> days = new ArrayList<>();
        String[] names = {"Mon", "Tue", "Wed", "Thu", "Fri"};
        for (int i = 0; i < 5; i++) {
            LocalDate day = monday.plusDays(i);
            List<Map<String, Object>> slots = new ArrayList<>();
            for (BookingRequest b : bs) {
                if (b.getSlotStart() == null || !inBranch(b.getBranchId(), selected, def)) continue;
                ZonedDateTime z = b.getSlotStart().atZone(zone);
                if (!z.toLocalDate().equals(day)) continue;
                String status = "CONFIRMED".equals(b.getStatus()) || "COMPLETED".equals(b.getStatus()) ? "Confirmed"
                        : "SENT_TO_RECEPTIONIST".equals(b.getStatus()) || "COLLECTING".equals(b.getStatus()) ? "Held" : null;
                if (status == null) continue;
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("time", String.format("%02d:%02d", z.getHour(), z.getMinute()));
                s.put("label", (b.getTreatment() == null ? "Booking" : b.getTreatment()) + " · " + status
                        + ("Held".equals(status) ? " — pending confirm" : ""));
                s.put("status", status);
                slots.add(s);
                if (slots.size() >= 3) break;
            }
            Map<String, Object> free = new LinkedHashMap<>();
            free.put("time", ""); free.put("label", "+ bot offers free slots only"); free.put("status", "Free");
            slots.add(free);
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("day", names[i]); d.put("date", day.toString()); d.put("slots", slots);
            days.add(d);
        }
        return days;
    }

    static String text(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
    static boolean bool(Object v, boolean fallback) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v == null) return fallback;
        return Boolean.parseBoolean(String.valueOf(v));
    }
    static Long longValue(Object v) {
        if (v == null || String.valueOf(v).trim().isEmpty()) return null;
        if (v instanceof Number) return ((Number) v).longValue();
        return Long.parseLong(String.valueOf(v).trim());
    }
}
