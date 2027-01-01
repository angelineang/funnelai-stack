package com.clinicbot.service;

import com.clinicbot.domain.CannedReply;
import com.clinicbot.domain.InboxAssignmentAudit;
import com.clinicbot.domain.InboxPresence;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CannedReplyRepository;
import com.clinicbot.repository.InboxAssignmentAuditRepository;
import com.clinicbot.repository.InboxPresenceRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PortalUserRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mature team inbox behind the Chatbot conversation list (one home):
 * assignment / unassigned / My chats, canned replies EN/MS/ZH,
 * first-response SLA timer + per-staff report, collision presence.
 * Everything is tenant-scoped; old rows read as unassigned / no SLA clock.
 */
@Service
public class TeamInboxService {

    public static final int DEFAULT_SLA_MINUTES = 15;
    static final long VIEWING_TTL_SECONDS = 45L;
    static final long TYPING_TTL_SECONDS = 12L;
    private static final int MAX_ASSIGNMENTS = 1000;

    private final LeadRepository leadRepo;
    private final PortalUserRepository userRepo;
    private final TenantRepository tenantRepo;
    private final CannedReplyRepository cannedRepo;
    private final InboxAssignmentAuditRepository auditRepo;
    private final InboxPresenceRepository presenceRepo;

    public TeamInboxService(LeadRepository leadRepo, PortalUserRepository userRepo,
                            TenantRepository tenantRepo, CannedReplyRepository cannedRepo,
                            InboxAssignmentAuditRepository auditRepo,
                            InboxPresenceRepository presenceRepo) {
        this.leadRepo = leadRepo;
        this.userRepo = userRepo;
        this.tenantRepo = tenantRepo;
        this.cannedRepo = cannedRepo;
        this.auditRepo = auditRepo;
        this.presenceRepo = presenceRepo;
    }

    // ---- helpers ----

    public static int slaTargetMinutes(Tenant tenant) {
        Integer value = tenant == null ? null : tenant.getInboxSlaMinutes();
        if (value == null || value.intValue() < 1) return DEFAULT_SLA_MINUTES;
        return Math.min(240, value.intValue());
    }

    static String displayName(PortalUser user) {
        if (user == null) return null;
        if (user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()) {
            return user.getDisplayName().trim();
        }
        if (user.getUsername() != null && !user.getUsername().trim().isEmpty()) {
            return user.getUsername().trim();
        }
        return user.getEmail();
    }

    private List<PortalUser> staffOf(Long tenantId) {
        List<PortalUser> out = new ArrayList<PortalUser>();
        for (PortalUser user : userRepo.findByTenant_Id(tenantId)) {
            if (user.isActive()) out.add(user);
        }
        Collections.sort(out, new Comparator<PortalUser>() {
            public int compare(PortalUser a, PortalUser b) {
                String an = displayName(a) == null ? "" : displayName(a);
                String bn = displayName(b) == null ? "" : displayName(b);
                return an.compareToIgnoreCase(bn);
            }
        });
        return out;
    }

    private Map<Long, PortalUser> staffById(Long tenantId) {
        Map<Long, PortalUser> map = new HashMap<Long, PortalUser>();
        for (PortalUser user : staffOf(tenantId)) map.put(user.getId(), user);
        return map;
    }

    /** SLA clock runs only while a handover still waits for its first human reply. */
    static Instant waitingSince(Lead lead) {
        if (lead == null || !lead.isHandover()) return null;
        Instant start = lead.getHandoverAt() != null ? lead.getHandoverAt()
                : (lead.getLastMessageAt() != null ? lead.getLastMessageAt() : lead.getCreatedAt());
        if (start == null) return null;
        Instant responded = lead.getFirstStaffResponseAt();
        // A response recorded for an earlier episode does not stop a new clock;
        // recordFirstResponse clears the wait by stamping after handoverAt.
        if (responded != null && !responded.isBefore(start)) return null;
        return start;
    }

    /** ok / warning (due within 5 min or last third) / breached / none. */
    static String slaState(Instant waitingSince, int targetMinutes, Instant now) {
        if (waitingSince == null || now == null) return "none";
        Instant due = waitingSince.plusSeconds(targetMinutes * 60L);
        if (!now.isBefore(due)) return "breached";
        long warnSeconds = Math.min(5L * 60L, Math.max(60L, targetMinutes * 20L));
        if (!now.isBefore(due.minusSeconds(warnSeconds))) return "warning";
        return "ok";
    }

    static Map<String, Object> slaView(Lead lead, int targetMinutes, Instant now) {
        Instant since = waitingSince(lead);
        Map<String, Object> sla = new LinkedHashMap<String, Object>();
        sla.put("targetMinutes", Integer.valueOf(targetMinutes));
        sla.put("state", slaState(since, targetMinutes, now));
        sla.put("waitingSince", since);
        sla.put("dueAt", since == null ? null : since.plusSeconds(targetMinutes * 60L));
        sla.put("waitingSeconds", since == null ? null
                : Long.valueOf(Math.max(0L, Duration.between(since, now).getSeconds())));
        sla.put("firstStaffResponseAt", lead == null ? null : lead.getFirstStaffResponseAt());
        return sla;
    }

    // ---- overview ----

    @Transactional
    public Map<String, Object> overview(Tenant tenant, PortalUser me) {
        Instant now = Instant.now();
        int target = slaTargetMinutes(tenant);
        List<PortalUser> staff = staffOf(tenant.getId());
        Map<Long, PortalUser> byId = new HashMap<Long, PortalUser>();
        List<Map<String, Object>> staffRows = new ArrayList<Map<String, Object>>();
        for (PortalUser user : staff) {
            byId.put(user.getId(), user);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", user.getId());
            row.put("name", displayName(user));
            row.put("me", Boolean.valueOf(me != null && user.getId().equals(me.getId())));
            staffRows.add(row);
        }

        Map<String, Object> assignments = new LinkedHashMap<String, Object>();
        long mine = 0, unassigned = 0, assigned = 0, slaWarning = 0, slaBreached = 0;
        Map<Long, Long> openByStaff = new HashMap<Long, Long>();
        List<Lead> leads = leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        int seen = 0;
        for (Lead lead : leads) {
            if (seen++ >= MAX_ASSIGNMENTS) break;
            if (lead.getWaUser() == null || assignments.containsKey(lead.getWaUser())) continue;
            // Comment / Lead Ads form leads have no chat thread (Social Publisher
            // owns comments), so they never count in the team inbox.
            if (lead.getWaUser().startsWith("fb-comment:")
                    || lead.getWaUser().startsWith("ig-comment:")
                    || lead.getWaUser().startsWith("fb-lead:")) continue;
            Long assignee = lead.getAssignedUserId();
            String state = slaState(waitingSince(lead), target, now);
            if (assignee == null) unassigned++; else {
                assigned++;
                Long count = openByStaff.get(assignee);
                openByStaff.put(assignee, Long.valueOf(count == null ? 1 : count.longValue() + 1));
                if (me != null && assignee.equals(me.getId())) mine++;
            }
            if ("warning".equals(state)) slaWarning++;
            if ("breached".equals(state)) slaBreached++;
            // Only ship rows the list needs: assigned or on an SLA clock.
            if (assignee == null && "none".equals(state)) continue;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("assignedUserId", assignee);
            row.put("assignedName", assignee == null ? null : displayName(byId.get(assignee)));
            row.put("assignedAt", lead.getAssignedAt());
            row.put("sla", slaView(lead, target, now));
            assignments.put(lead.getWaUser(), row);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Object> meRow = new LinkedHashMap<String, Object>();
        meRow.put("id", me == null ? null : me.getId());
        meRow.put("name", displayName(me));
        out.put("me", meRow);
        out.put("staff", staffRows);
        out.put("assignments", assignments);
        Map<String, Object> counts = new LinkedHashMap<String, Object>();
        counts.put("mine", Long.valueOf(mine));
        counts.put("unassigned", Long.valueOf(unassigned));
        counts.put("assigned", Long.valueOf(assigned));
        counts.put("slaWarning", Long.valueOf(slaWarning));
        counts.put("slaBreached", Long.valueOf(slaBreached));
        out.put("counts", counts);
        out.put("slaTargetMinutes", Integer.valueOf(target));
        out.put("canned", cannedList(tenant.getId()));
        out.put("presence", presenceRows(tenant.getId(), null, me, now));
        out.put("report", report(tenant.getId(), staff, openByStaff, now));
        out.put("serverNow", now);
        return out;
    }

    /** Per-staff first-response report, last 30 days, from the audit log. */
    List<Map<String, Object>> report(Long tenantId, List<PortalUser> staff,
                                     Map<Long, Long> openByStaff, Instant now) {
        Map<Long, long[]> stats = new HashMap<Long, long[]>(); // count,totalSec,within,breached
        Map<Long, String> names = new HashMap<Long, String>();
        for (PortalUser user : staff) names.put(user.getId(), displayName(user));
        Instant from = now.minusSeconds(30L * 24L * 3600L);
        for (InboxAssignmentAudit row : auditRepo
                .findByTenantIdAndActionAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                        tenantId, InboxAssignmentAudit.FIRST_RESPONSE, from)) {
            Long actor = row.getActorUserId();
            if (actor == null) continue;
            if (!names.containsKey(actor) && row.getActorName() != null) {
                names.put(actor, row.getActorName());
            }
            long[] s = stats.get(actor);
            if (s == null) { s = new long[4]; stats.put(actor, s); }
            s[0]++;
            if (row.getResponseSeconds() != null) {
                s[1] += row.getResponseSeconds().longValue();
                if (Boolean.TRUE.equals(row.getSlaBreached())) s[3]++; else s[2]++;
            }
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<Long, String> entry : names.entrySet()) {
            long[] s = stats.get(entry.getKey());
            long count = s == null ? 0 : s[0];
            long timed = s == null ? 0 : s[2] + s[3];
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("userId", entry.getKey());
            row.put("name", entry.getValue());
            row.put("firstResponses30d", Long.valueOf(count));
            row.put("avgFirstResponseMinutes", timed == 0 ? null
                    : Double.valueOf(Math.round((s[1] / 60.0 / timed) * 10.0) / 10.0));
            row.put("withinSlaPct", timed == 0 ? null
                    : Long.valueOf(Math.round(100.0 * s[2] / timed)));
            row.put("breached30d", Long.valueOf(s == null ? 0 : s[3]));
            Long open = openByStaff.get(entry.getKey());
            row.put("assignedOpen", Long.valueOf(open == null ? 0 : open.longValue()));
            out.add(row);
        }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                long av = ((Number) a.get("firstResponses30d")).longValue();
                long bv = ((Number) b.get("firstResponses30d")).longValue();
                if (av != bv) return av > bv ? -1 : 1;
                return String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name")));
            }
        });
        return out;
    }

    // ---- assignment ----

    /**
     * Assign / reassign / unassign (assigneeId null). A merged customer moves
     * together: every channel lead with the same customerId follows.
     * Re-assigning the same person is a no-op (no duplicate audit row).
     */
    @Transactional
    public Map<String, Object> assign(Tenant tenant, PortalUser actor, String waUser, Long assigneeId) {
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        Lead lead = leadRepo.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
        if (lead == null) throw new IllegalArgumentException("Conversation not found");
        PortalUser assignee = null;
        if (assigneeId != null) {
            assignee = userRepo.findById(assigneeId).orElse(null);
            if (assignee == null || !assignee.isActive()
                    || assignee.getTenant() == null
                    || !tenant.getId().equals(assignee.getTenant().getId())) {
                throw new IllegalArgumentException("Choose a staff member of this company.");
            }
        }
        Map<Long, PortalUser> byId = staffById(tenant.getId());
        List<Lead> targets = new ArrayList<Lead>();
        targets.add(lead);
        if (lead.getCustomerId() != null) {
            for (Lead sibling : leadRepo.findByTenantIdAndCustomerId(tenant.getId(), lead.getCustomerId())) {
                if (!sibling.getId().equals(lead.getId())) targets.add(sibling);
            }
        }
        Instant now = Instant.now();
        boolean changed = false;
        for (Lead target : targets) {
            Long from = target.getAssignedUserId();
            if (from == null ? assigneeId == null : from.equals(assigneeId)) continue;
            target.setAssignedUserId(assigneeId);
            target.setAssignedAt(assigneeId == null ? null : now);
            leadRepo.save(target);
            InboxAssignmentAudit audit = new InboxAssignmentAudit();
            audit.setTenantId(tenant.getId());
            audit.setLeadId(target.getId());
            audit.setWaUser(target.getWaUser());
            audit.setAction(assigneeId == null ? InboxAssignmentAudit.UNASSIGN
                    : (from == null ? InboxAssignmentAudit.ASSIGN : InboxAssignmentAudit.REASSIGN));
            audit.setFromUserId(from);
            audit.setFromUserName(from == null ? null : displayName(byId.get(from)));
            audit.setToUserId(assigneeId);
            audit.setToUserName(displayName(assignee));
            audit.setActorUserId(actor == null ? null : actor.getId());
            audit.setActorName(displayName(actor));
            audit.setCreatedAt(now);
            auditRepo.save(audit);
            changed = true;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("waUser", lead.getWaUser());
        out.put("assignedUserId", lead.getAssignedUserId());
        out.put("assignedName", displayName(assignee));
        out.put("assignedAt", lead.getAssignedAt());
        out.put("changed", Boolean.valueOf(changed));
        out.put("history", history(tenant.getId(), lead.getWaUser(), byId));
        return out;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> history(Long tenantId, String waUser) {
        return history(tenantId, waUser, staffById(tenantId));
    }

    private List<Map<String, Object>> history(Long tenantId, String waUser, Map<Long, PortalUser> byId) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (InboxAssignmentAudit row : auditRepo
                .findByTenantIdAndWaUserOrderByCreatedAtDesc(tenantId, waUser)) {
            if (out.size() >= 50) break;
            Map<String, Object> view = new LinkedHashMap<String, Object>();
            view.put("id", row.getId());
            view.put("action", row.getAction());
            view.put("fromName", row.getFromUserName() != null ? row.getFromUserName()
                    : (row.getFromUserId() == null ? null : displayName(byId.get(row.getFromUserId()))));
            view.put("toName", row.getToUserName() != null ? row.getToUserName()
                    : (row.getToUserId() == null ? null : displayName(byId.get(row.getToUserId()))));
            view.put("actorName", row.getActorName());
            view.put("responseSeconds", row.getResponseSeconds());
            view.put("slaBreached", row.getSlaBreached());
            view.put("createdAt", row.getCreatedAt());
            out.add(view);
        }
        return out;
    }

    /**
     * Record a human reply. Only the first reply of a handover episode (or the
     * first ever) writes an audit row, so retries/duplicates never inflate the
     * report. waitingSince is captured before the reply (a voluntary takeover
     * starts handover during the reply and must not fake a 0-second SLA).
     */
    @Transactional
    public void recordFirstResponse(Tenant tenant, String waUser, PortalUser actor,
                                    Instant waitingSince, Instant repliedAt) {
        if (tenant == null || waUser == null) return;
        Lead lead = leadRepo.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null) return;
        Instant at = repliedAt == null ? Instant.now() : repliedAt;
        boolean firstEver = lead.getFirstStaffResponseAt() == null;
        boolean firstOfEpisode = waitingSince != null
                && (lead.getFirstStaffResponseAt() == null
                    || lead.getFirstStaffResponseAt().isBefore(waitingSince));
        if (!firstEver && !firstOfEpisode) return;
        lead.setFirstStaffResponseAt(at);
        leadRepo.save(lead);
        InboxAssignmentAudit audit = new InboxAssignmentAudit();
        audit.setTenantId(tenant.getId());
        audit.setLeadId(lead.getId());
        audit.setWaUser(lead.getWaUser());
        audit.setAction(InboxAssignmentAudit.FIRST_RESPONSE);
        audit.setToUserId(lead.getAssignedUserId());
        audit.setActorUserId(actor == null ? null : actor.getId());
        audit.setActorName(displayName(actor));
        if (waitingSince != null) {
            long seconds = Math.max(0L, Duration.between(waitingSince, at).getSeconds());
            int target = slaTargetMinutes(tenant);
            audit.setResponseSeconds(Long.valueOf(seconds));
            audit.setSlaTargetMinutes(Integer.valueOf(target));
            audit.setSlaBreached(Boolean.valueOf(seconds > target * 60L));
        }
        audit.setCreatedAt(at);
        auditRepo.save(audit);
    }

    /** Snapshot for the reply path: the SLA clock start before staff reply. */
    @Transactional(readOnly = true)
    public Instant waitingSinceFor(Tenant tenant, String waUser) {
        Lead lead = leadRepo.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        return waitingSince(lead);
    }

    @Transactional
    public Map<String, Object> saveSlaTarget(Tenant tenant, Integer minutes) {
        if (minutes == null || minutes.intValue() < 1 || minutes.intValue() > 240) {
            throw new IllegalArgumentException("SLA target must be 1-240 minutes.");
        }
        tenant.setInboxSlaMinutes(minutes);
        tenantRepo.save(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("slaTargetMinutes", Integer.valueOf(slaTargetMinutes(tenant)));
        return out;
    }

    // ---- canned replies ----

    @Transactional(readOnly = true)
    public List<Map<String, Object>> cannedList(Long tenantId) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (CannedReply row : cannedRepo.findByTenantIdOrderByTitleAsc(tenantId)) {
            if (row.isActive()) out.add(cannedView(row));
        }
        return out;
    }

    static Map<String, Object> cannedView(CannedReply row) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", row.getId());
        view.put("title", row.getTitle());
        view.put("shortcut", row.getShortcut());
        view.put("bodyEn", row.getBodyEn());
        view.put("bodyMs", row.getBodyMs());
        view.put("bodyZh", row.getBodyZh());
        view.put("updatedAt", row.getUpdatedAt());
        return view;
    }

    /** Body for a language with honest fallback EN -> MS -> ZH. */
    static String cannedBody(CannedReply row, String lang) {
        String first = "ms".equals(lang) ? row.getBodyMs()
                : "zh".equals(lang) ? row.getBodyZh() : row.getBodyEn();
        if (first != null && !first.trim().isEmpty()) return first;
        if (row.getBodyEn() != null && !row.getBodyEn().trim().isEmpty()) return row.getBodyEn();
        if (row.getBodyMs() != null && !row.getBodyMs().trim().isEmpty()) return row.getBodyMs();
        return row.getBodyZh() == null ? "" : row.getBodyZh();
    }

    private static String clean(Object value, int max) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return null;
        return text.length() > max ? text.substring(0, max) : text;
    }

    @Transactional
    public Map<String, Object> saveCanned(Tenant tenant, PortalUser actor, Long id,
                                          Map<String, Object> body) {
        if (body == null) body = Collections.emptyMap();
        String title = clean(body.get("title"), 128);
        String shortcut = clean(body.get("shortcut"), 64);
        if (shortcut != null) shortcut = shortcut.replaceAll("^/+", "").toLowerCase();
        String en = clean(body.get("bodyEn"), 4000);
        String ms = clean(body.get("bodyMs"), 4000);
        String zh = clean(body.get("bodyZh"), 4000);
        if (title == null) throw new IllegalArgumentException("Give the canned reply a title.");
        if (en == null && ms == null && zh == null) {
            throw new IllegalArgumentException("Write the reply in at least one language.");
        }
        CannedReply row;
        if (id == null) {
            row = new CannedReply();
            row.setTenantId(tenant.getId());
            row.setCreatedByUserId(actor == null ? null : actor.getId());
        } else {
            row = cannedRepo.findByIdAndTenantId(id, tenant.getId()).orElse(null);
            if (row == null || !row.isActive()) {
                throw new IllegalArgumentException("Canned reply not found");
            }
        }
        if (shortcut != null) {
            for (CannedReply other : cannedRepo.findByTenantIdOrderByTitleAsc(tenant.getId())) {
                if (!other.isActive()) continue;
                if (row.getId() != null && row.getId().equals(other.getId())) continue;
                if (shortcut.equalsIgnoreCase(other.getShortcut() == null ? "" : other.getShortcut())) {
                    throw new IllegalArgumentException("Shortcut /" + shortcut + " is already used.");
                }
            }
        }
        row.setTitle(title);
        row.setShortcut(shortcut);
        row.setBodyEn(en);
        row.setBodyMs(ms);
        row.setBodyZh(zh);
        row.setActive(Boolean.TRUE);
        row.setUpdatedAt(Instant.now());
        return cannedView(cannedRepo.save(row));
    }

    @Transactional
    public void deleteCanned(Tenant tenant, Long id) {
        CannedReply row = cannedRepo.findByIdAndTenantId(id, tenant.getId()).orElse(null);
        if (row == null) throw new IllegalArgumentException("Canned reply not found");
        row.setActive(Boolean.FALSE);
        row.setUpdatedAt(Instant.now());
        cannedRepo.save(row);
    }

    /** Starter set for an empty list. Idempotent by shortcut. */
    @Transactional
    public List<Map<String, Object>> seedCanned(Tenant tenant, PortalUser actor) {
        String[][] starters = {
            {"Thank you / Terima kasih / 谢谢", "thanks",
             "Thank you for messaging us! Our team will reply shortly.",
             "Terima kasih kerana menghubungi kami! Pasukan kami akan membalas sebentar lagi.",
             "谢谢您联系我们！我们的团队会尽快回复。"},
            {"Ask name & phone", "namephone",
             "May I have your name and phone number so our team can follow up?",
             "Boleh saya tahu nama dan nombor telefon anda supaya pasukan kami boleh membuat susulan?",
             "请问您的姓名和电话号码是？方便我们的团队跟进。"},
            {"Checking slot (team confirms)", "checkslot",
             "Let us check that slot first — our team will confirm with you as soon as possible. The slot is not confirmed yet.",
             "Kami semak slot itu dahulu — pasukan kami akan sahkan secepat mungkin. Slot itu belum disahkan lagi.",
             "我们先核对这个时段 — 团队会尽快跟您确认。这个时段还没有确认。"},
            {"Anything else?", "else",
             "Is there anything else we can help you with?",
             "Ada apa-apa lagi yang boleh kami bantu?",
             "还有什么可以帮您的吗？"}
        };
        for (String[] starter : starters) {
            boolean exists = false;
            for (CannedReply row : cannedRepo.findByTenantIdOrderByTitleAsc(tenant.getId())) {
                if (row.isActive() && starter[1].equalsIgnoreCase(
                        row.getShortcut() == null ? "" : row.getShortcut())) {
                    exists = true;
                    break;
                }
            }
            if (exists) continue;
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("title", starter[0]);
            body.put("shortcut", starter[1]);
            body.put("bodyEn", starter[2]);
            body.put("bodyMs", starter[3]);
            body.put("bodyZh", starter[4]);
            saveCanned(tenant, actor, null, body);
        }
        return cannedList(tenant.getId());
    }

    // ---- presence / collision ----

    static long presenceTtlSeconds(String state) {
        return InboxPresence.TYPING.equals(state) ? TYPING_TTL_SECONDS : VIEWING_TTL_SECONDS;
    }

    static boolean presenceLive(InboxPresence row, Instant now) {
        return row != null && row.getExpiresAt() != null && row.getExpiresAt().isAfter(now);
    }

    /** Heartbeat. Returns other staff currently viewing/typing this chat. */
    @Transactional
    public List<Map<String, Object>> heartbeat(Tenant tenant, PortalUser me,
                                               String waUser, String state) {
        if (me == null) throw new IllegalArgumentException("Sign in again.");
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        String cleanState = InboxPresence.TYPING.equals(state)
                ? InboxPresence.TYPING : InboxPresence.VIEWING;
        Instant now = Instant.now();
        presenceRepo.deleteByExpiresAtBefore(now);
        InboxPresence row = presenceRepo
                .findByTenantIdAndWaUserAndUserId(tenant.getId(), waUser.trim(), me.getId())
                .orElse(null);
        if (row == null) {
            row = new InboxPresence();
            row.setTenantId(tenant.getId());
            row.setWaUser(waUser.trim());
            row.setUserId(me.getId());
        }
        // Typing wins over a viewing heartbeat that lands right after it.
        boolean keepTyping = InboxPresence.TYPING.equals(row.getState())
                && presenceLive(row, now) && InboxPresence.VIEWING.equals(cleanState)
                && row.getUpdatedAt() != null
                && row.getUpdatedAt().isAfter(now.minusSeconds(TYPING_TTL_SECONDS));
        if (!keepTyping) row.setState(cleanState);
        row.setUserName(displayName(me));
        row.setUpdatedAt(now);
        row.setExpiresAt(now.plusSeconds(presenceTtlSeconds(row.getState())));
        presenceRepo.save(row);
        return presenceRows(tenant.getId(), waUser.trim(), me, now);
    }

    @Transactional
    public void leavePresence(Tenant tenant, PortalUser me, String waUser) {
        if (me == null || waUser == null) return;
        presenceRepo.deleteByTenantIdAndWaUserAndUserId(tenant.getId(), waUser.trim(), me.getId());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> presence(Tenant tenant, PortalUser me, String waUser) {
        return presenceRows(tenant.getId(), waUser, me, Instant.now());
    }

    private List<Map<String, Object>> presenceRows(Long tenantId, String waUser,
                                                   PortalUser me, Instant now) {
        List<InboxPresence> rows = waUser == null
                ? presenceRepo.findByTenantIdAndExpiresAtAfter(tenantId, now)
                : presenceRepo.findByTenantIdAndWaUserAndExpiresAtAfter(tenantId, waUser, now);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (InboxPresence row : rows) {
            if (!presenceLive(row, now)) continue;
            if (me != null && me.getId().equals(row.getUserId())) continue;
            Map<String, Object> view = new LinkedHashMap<String, Object>();
            view.put("waUser", row.getWaUser());
            view.put("userId", row.getUserId());
            view.put("name", row.getUserName());
            view.put("state", row.getState());
            view.put("expiresAt", row.getExpiresAt());
            out.add(view);
            if (out.size() >= 200) break;
        }
        return out;
    }
}
