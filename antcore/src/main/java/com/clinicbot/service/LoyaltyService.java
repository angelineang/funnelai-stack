package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyCard;
import com.clinicbot.domain.LoyaltyStamp;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.repository.LoyaltyStampRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stamp card on a customer record. The customer redeems a full card in chat. It stays claimed until staff add another. */
@Service
public class LoyaltyService {

    static final String DEFAULT_NAME = "Stamp card";
    static final int DEFAULT_GOAL = 10;
    static final String DEFAULT_REWARD = "a reward from the clinic";

    private final LeadRepository leadRepository;
    private final LoyaltyStampRepository loyaltyStampRepository;
    private final LoyaltyCardRepository loyaltyCardRepository;
    private final TenantRepository tenantRepository;
    private final PromotionRepository promotionRepository;
    private final ConversationService conversationService;
    private final TransactionTemplate tx;

    public LoyaltyService(LeadRepository leadRepository,
                          LoyaltyStampRepository loyaltyStampRepository,
                          LoyaltyCardRepository loyaltyCardRepository,
                          TenantRepository tenantRepository,
                          PromotionRepository promotionRepository,
                          ConversationService conversationService,
                          PlatformTransactionManager transactionManager) {
        this.leadRepository = leadRepository;
        this.loyaltyStampRepository = loyaltyStampRepository;
        this.loyaltyCardRepository = loyaltyCardRepository;
        this.tenantRepository = tenantRepository;
        this.promotionRepository = promotionRepository;
        this.conversationService = conversationService;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Map<String, Object> program(Tenant tenant) {
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        List<LoyaltyPrograms.Program> programs = programsOf(tenant);
        LoyaltyPrograms.Program selected = LoyaltyPrograms.select(programs, null, month);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("programs", LoyaltyPrograms.view(programs, month));
        if (selected != null) {
            out.put("name", selected.name);
            out.put("goal", Integer.valueOf(selected.goal));
            out.put("reward", selected.reward);
            out.put("id", selected.id);
            out.put("month", selected.month == null ? "" : selected.month);
        }
        return out;
    }

    public Map<String, Object> savePrograms(Tenant tenant, List<?> raw) {
        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.parseSave(raw);
        String json = LoyaltyPrograms.write(programs);
        tx.execute(status -> {
            tenant.setLoyaltyPrograms(json);
            LoyaltyPrograms.Program first = programs.get(0);
            tenant.setLoyaltyCardName(first.name);
            tenant.setLoyaltyGoal(Integer.valueOf(first.goal));
            tenant.setLoyaltyReward(first.reward);
            tenantRepository.save(tenant);
            return null;
        });
        return program(tenant);
    }

    public Map<String, Object> saveProgram(Tenant tenant, String name, Integer goal, String rewardText) {
        if (name != null && !name.trim().isEmpty()) {
            String trimmed = name.trim();
            if (trimmed.length() > 64) {
                trimmed = trimmed.substring(0, 64);
            }
            tenant.setLoyaltyCardName(trimmed);
        }
        if (goal != null) {
            int value = goal.intValue();
            if (value < 2 || value > 24) {
                throw new IllegalArgumentException("Stamp goal must be from 2 to 24.");
            }
            tenant.setLoyaltyGoal(Integer.valueOf(value));
        }
        if (rewardText != null && !rewardText.trim().isEmpty()) {
            String trimmed = rewardText.trim();
            if (trimmed.length() > 160) {
                trimmed = trimmed.substring(0, 160);
            }
            tenant.setLoyaltyReward(trimmed);
        }
        tenantRepository.save(tenant);
        return program(tenant);
    }

    public Map<String, Object> card(Tenant tenant, Lead lead) {
        return card(tenant, lead, null);
    }

    /** Stamp events this company created. The legacy default card is not an event. */
    public List<Map<String, Object>> events(Tenant tenant) {
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        String json = tenant == null ? null : tenant.getLoyaltyPrograms();
        return LoyaltyPrograms.view(LoyaltyPrograms.saved(json), month);
    }

    /** Stamp events already on this customer. */
    public List<Map<String, Object>> cards(Tenant tenant, Lead lead) {
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.saved(tenant == null ? null : tenant.getLoyaltyPrograms());
        List<LoyaltyCard> stored = lead == null || lead.getWaUser() == null
                ? new ArrayList<LoyaltyCard>()
                : loyaltyCardRepository.findByTenantIdAndWaUserOrderByIdAsc(tenant.getId(), lead.getWaUser());
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            String yearMonth = cardMonth(program, month);
            LoyaltyCard match = null;
            for (int c = 0; c < stored.size(); c++) {
                LoyaltyCard row = stored.get(c);
                if (program.id.equals(row.getProgramId()) && yearMonth.equals(row.getYearMonth())) {
                    match = row;
                }
            }
            if (match == null) {
                continue;
            }
            Map<String, Object> out = card(tenant, lead, program.id);
            rows.add(out);
        }
        return rows;
    }

    /** Puts one existing stamp event on a customer. A second apply leaves the stamps as they are. */
    public Map<String, Object> apply(Tenant tenant, String waUser, String programId) {
        Lead lead = requireLead(tenant, waUser);
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = savedProgram(tenant, programId);
        if (program == null) {
            throw new IllegalArgumentException("Choose a stamp event.");
        }
        requireOpen(program, month);
        tx.execute(status -> {
            LoyaltyCard card = cardRow(tenant, lead, program, month);
            loyaltyCardRepository.save(card);
            return null;
        });
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("cards", cards(tenant, lead));
        out.put("events", events(tenant));
        return out;
    }

    private LoyaltyPrograms.Program savedProgram(Tenant tenant, String programId) {
        if (programId == null || programId.trim().isEmpty()) {
            return null;
        }
        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.saved(tenant == null ? null : tenant.getLoyaltyPrograms());
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            if (programId.trim().equals(program.id)) {
                return program;
            }
        }
        return null;
    }

    public Map<String, Object> card(Tenant tenant, Lead lead, String programId) {
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = requireProgram(tenant, programId, month);
        int stamps = balance(tenant, lead, program, month);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", program.id);
        out.put("name", program.name);
        out.put("event", program.event == null || program.event.isEmpty() ? program.name : program.event);
        out.put("promotionId", program.promotionId == null ? "" : program.promotionId);
        out.put("goal", Integer.valueOf(program.goal));
        out.put("reward", program.reward);
        out.put("month", cardMonth(program, month));
        String status = cardStatus(tenant, program, storedCard(tenant, lead, program, month), month);
        out.put("open", Boolean.valueOf("active".equals(status)));
        out.put("stamps", Integer.valueOf(stamps));
        out.put("status", status);
        out.put("full", Boolean.valueOf("active".equals(status) && stamps >= program.goal));
        return out;
    }

    /**
     * The stamp row is saved on its own. The customer note is sent after that,
     * so a WhatsApp failure cannot roll the stamp back or turn into a 500.
     */
    public Map<String, Object> stamp(Tenant tenant, String waUser, String programId, boolean notify) {
        Lead lead = requireLead(tenant, waUser);
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = requireProgram(tenant, programId, month);
        requireOpen(program, month);
        int next = tx.execute(status -> {
            LoyaltyCard card = cardRow(tenant, lead, program, month);
            String cardState = cardStatus(tenant, program, card, month);
            if ("claimed".equals(cardState)) {
                throw new IllegalArgumentException("This stamp card is claimed.");
            }
            if ("expired".equals(cardState)) {
                throw new IllegalArgumentException("This stamp card has expired.");
            }
            int updated = addStamp(card.getStamps(), program.goal);
            card.setStamps(updated);
            loyaltyCardRepository.save(card);
            lead.setLoyaltyStamps(Integer.valueOf(updated));
            leadRepository.save(lead);
            LoyaltyStamp event = new LoyaltyStamp();
            event.setTenantId(tenant.getId());
            event.setWaUser(lead.getWaUser());
            event.setStampsAfter(updated);
            event.setProgramId(program.id);
            event.setYearMonth(cardMonth(program, month));
            event.setKind("stamp");
            loyaltyStampRepository.save(event);
            return Integer.valueOf(updated);
        }).intValue();
        String message = stampMessage(label(program), next, program.goal, program.reward);
        return finish(tenant, lead, program.id, message, notify);
    }

    public Map<String, Object> redeem(Tenant tenant, String waUser, String programId, boolean notify) {
        Lead lead = requireLead(tenant, waUser);
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = requireProgram(tenant, programId, month);
        requireOpen(program, month);
        tx.execute(status -> {
            LoyaltyCard card = cardRow(tenant, lead, program, month);
            if (!"active".equals(cardStatus(tenant, program, card, month)) || card.getStamps() < program.goal) {
                throw new IllegalArgumentException("The card is not full yet.");
            }
            card.setStatus("claimed");
            loyaltyCardRepository.save(card);
            leadRepository.save(lead);
            LoyaltyStamp event = new LoyaltyStamp();
            event.setTenantId(tenant.getId());
            event.setWaUser(lead.getWaUser());
            event.setStampsAfter(program.goal);
            event.setProgramId(program.id);
            event.setYearMonth(cardMonth(program, month));
            event.setKind("redeem");
            loyaltyStampRepository.save(event);
            return null;
        });
        String message = label(program) + " is claimed.";
        return finish(tenant, lead, program.id, message, notify);
    }

    /** The customer asked to redeem. A full card is claimed and recorded. Otherwise the status is repeated. */
    public String customerRedeem(Tenant tenant, Lead lead) {
        return customerRedeem(tenant, lead, null);
    }

    /** The customer asked to claim or redeem. A named full card is preferred when the message names it. */
    public String customerRedeem(Tenant tenant, Lead lead, String text) {
        List<Map<String, Object>> enrolled = cards(tenant, lead);
        if (enrolled.isEmpty()) {
            return "You do not have a stamp card yet.";
        }
        Map<String, Object> named = namedCard(enrolled, text);
        if (named != null && !Boolean.TRUE.equals(named.get("full"))) {
            if ("claimed".equals(String.valueOf(named.get("status")))) {
                return "That stamp card is claimed.";
            }
            if ("expired".equals(String.valueOf(named.get("status")))) {
                return "That stamp card has expired.";
            }
            return statusLines(activeCards(enrolled)) + "\nSay claim or redeem when a card is full.";
        }
        String programId = "";
        if (named != null && Boolean.TRUE.equals(named.get("full"))) {
            programId = String.valueOf(named.get("id"));
        } else {
            for (int i = 0; i < enrolled.size(); i++) {
                Map<String, Object> row = enrolled.get(i);
                if (Boolean.TRUE.equals(row.get("full"))) {
                    programId = String.valueOf(row.get("id"));
                    break;
                }
            }
        }
        if (programId.isEmpty()) {
            List<Map<String, Object>> active = activeCards(enrolled);
            if (!active.isEmpty()) {
                return statusLines(active) + "\nSay claim or redeem when a card is full.";
            }
            for (int i = 0; i < enrolled.size(); i++) {
                if ("claimed".equals(String.valueOf(enrolled.get(i).get("status")))) {
                    return "That stamp card is claimed.";
                }
            }
            return "That stamp card has expired.";
        }
        Map<String, Object> after = redeem(tenant, lead.getWaUser(), programId, false);
        Object message = after.get("message");
        return message == null ? "" : String.valueOf(message);
    }

    /** A hello only mentions stamp events that are still active, with the card chops. */
    public String statusForCustomer(Tenant tenant, Lead lead) {
        return statusLines(activeCards(cards(tenant, lead)));
    }

    public List<Map<String, Object>> history(Tenant tenant, Lead lead) {
        if (tenant == null || lead == null || lead.getWaUser() == null) {
            return new ArrayList<Map<String, Object>>();
        }
        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.saved(tenant.getLoyaltyPrograms());
        List<LoyaltyStamp> stored = loyaltyStampRepository.findByTenantIdAndWaUserOrderByCreatedAtDesc(
                tenant.getId(), lead.getWaUser());
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int limit = Math.min(stored.size(), 24);
        for (int i = 0; i < limit; i++) {
            LoyaltyStamp event = stored.get(i);
            String kind = event.getKind() == null || event.getKind().trim().isEmpty() ? "stamp" : event.getKind().trim();
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", event.getId());
            row.put("kind", kind);
            row.put("stampsAfter", Integer.valueOf(event.getStampsAfter()));
            row.put("programId", event.getProgramId() == null ? "" : event.getProgramId());
            row.put("event", programLabel(programs, event.getProgramId()));
            row.put("createdAt", event.getCreatedAt());
            rows.add(row);
        }
        return rows;
    }

    /** True when the customer is asking to use a full stamp card. */
    public static boolean wantsRedeem(String text) {
        if (text == null) {
            return false;
        }
        String value = text.toLowerCase();
        return hasWord(value, "redeem")
                || hasWord(value, "claim")
                || value.contains("tebus")
                || value.contains("兑换")
                || value.contains("换奖")
                || value.contains("tukar ganjaran");
    }

    static boolean hasWord(String value, String word) {
        if (value == null || word == null || word.isEmpty()) {
            return false;
        }
        int from = 0;
        while (from <= value.length() - word.length()) {
            int at = value.indexOf(word, from);
            if (at < 0) {
                return false;
            }
            boolean startOk = at == 0 || !Character.isLetterOrDigit(value.charAt(at - 1));
            int end = at + word.length();
            boolean endOk = end == value.length() || !Character.isLetterOrDigit(value.charAt(end));
            if (startOk && endOk) {
                return true;
            }
            from = at + 1;
        }
        return false;
    }

    static Map<String, Object> namedCard(List<Map<String, Object>> enrolled, String text) {
        if (enrolled == null || text == null || text.trim().isEmpty()) {
            return null;
        }
        String value = text.toLowerCase();
        Map<String, Object> best = null;
        int bestLen = 0;
        for (int i = 0; i < enrolled.size(); i++) {
            Map<String, Object> row = enrolled.get(i);
            if (row == null) {
                continue;
            }
            String event = row.get("event") == null ? "" : String.valueOf(row.get("event")).trim().toLowerCase();
            String name = row.get("name") == null ? "" : String.valueOf(row.get("name")).trim().toLowerCase();
            String label = event.length() >= name.length() ? event : name;
            int matched = mentionedLength(value, label);
            if (matched > bestLen) {
                best = row;
                bestLen = matched;
            }
        }
        return best;
    }

    static int mentionedLength(String message, String label) {
        if (message == null || label == null || label.length() < 3) {
            return 0;
        }
        if (message.contains(label)) {
            return label.length();
        }
        String[] parts = label.split("\\s+");
        if (parts.length >= 2) {
            String head = parts[0] + " " + parts[1];
            if (head.length() >= 5 && message.contains(head)) {
                return head.length();
            }
        }
        return 0;
    }

    static String chops(int stamps, int goal) {
        int total = Math.max(0, goal);
        int filled = Math.max(0, Math.min(stamps, total));
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < filled; i++) {
            marks.append("●");
        }
        for (int i = filled; i < total; i++) {
            marks.append("○");
        }
        return marks.toString();
    }

    static int addStamp(int current, int goal) {
        if (current >= goal) {
            throw new IllegalArgumentException("Card is full. Redeem the reward before another stamp.");
        }
        return current + 1;
    }

    static String stampMessage(String name, int stamps, int goal, String reward) {
        String card = name + "\n" + chops(stamps, goal) + "\n" + stamps + " of " + goal + ".";
        if (stamps >= goal) {
            return card + " " + reward + " is ready. Say claim or redeem when you want it.";
        }
        return card;
    }

    private static String statusLines(List<Map<String, Object>> enrolled) {
        if (enrolled == null || enrolled.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < enrolled.size(); i++) {
            Map<String, Object> row = enrolled.get(i);
            if (i > 0) {
                text.append("\n");
            }
            String name = row.get("event") == null ? "Stamp card" : String.valueOf(row.get("event"));
            int stamps = number(row.get("stamps"));
            int goal = number(row.get("goal"));
            text.append(name).append("\n").append(chops(stamps, goal));
        }
        return text.toString();
    }

    private static List<Map<String, Object>> activeCards(List<Map<String, Object>> enrolled) {
        List<Map<String, Object>> active = new ArrayList<Map<String, Object>>();
        if (enrolled == null) {
            return active;
        }
        for (int i = 0; i < enrolled.size(); i++) {
            Map<String, Object> row = enrolled.get(i);
            if (row != null && "active".equals(String.valueOf(row.get("status")))) {
                active.add(row);
            }
        }
        return active;
    }

    private String cardStatus(Tenant tenant, LoyaltyPrograms.Program program, LoyaltyCard card, String month) {
        if (card != null && "claimed".equals(card.getStatus())) {
            return "claimed";
        }
        if (program != null && program.month != null && !program.month.trim().isEmpty()
                && program.month.trim().compareTo(month) < 0) {
            return "expired";
        }
        if (promotionEnded(tenant, program)) {
            return "expired";
        }
        return "active";
    }

    private boolean promotionEnded(Tenant tenant, LoyaltyPrograms.Program program) {
        if (tenant == null || program == null || program.promotionId == null || program.promotionId.trim().isEmpty()) {
            return false;
        }
        Long id;
        try {
            id = Long.valueOf(program.promotionId.trim());
        } catch (NumberFormatException ex) {
            return false;
        }
        Promotion promo = promotionRepository.findByIdAndTenantId(id, tenant.getId()).orElse(null);
        if (promo == null || promo.getEndsOn() == null) {
            return false;
        }
        return promo.getEndsOn().isBefore(LocalDate.now(LoyaltyPrograms.ZONE));
    }

    private LoyaltyCard storedCard(Tenant tenant, Lead lead, LoyaltyPrograms.Program program, String month) {
        if (lead == null || lead.getWaUser() == null || program == null) {
            return null;
        }
        return loyaltyCardRepository
                .findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                        tenant.getId(), lead.getWaUser(), program.id, cardMonth(program, month))
                .orElse(null);
    }

    private static int number(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return 0;
    }

    private static String programLabel(List<LoyaltyPrograms.Program> programs, String programId) {
        if (programs == null || programId == null) {
            return "Stamp card";
        }
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            if (programId.equals(program.id)) {
                return label(program);
            }
        }
        return "Stamp card";
    }

    private static String label(LoyaltyPrograms.Program program) {
        if (program.event != null && !program.event.trim().isEmpty()) {
            return program.event.trim();
        }
        return program.name;
    }

    static String cardName(Tenant tenant) {
        if (tenant == null || tenant.getLoyaltyCardName() == null || tenant.getLoyaltyCardName().trim().isEmpty()) {
            return DEFAULT_NAME;
        }
        return tenant.getLoyaltyCardName().trim();
    }

    static int goal(Tenant tenant) {
        if (tenant == null || tenant.getLoyaltyGoal() == null) {
            return DEFAULT_GOAL;
        }
        int value = tenant.getLoyaltyGoal().intValue();
        if (value < 2 || value > 24) {
            return DEFAULT_GOAL;
        }
        return value;
    }

    static String reward(Tenant tenant) {
        if (tenant == null || tenant.getLoyaltyReward() == null || tenant.getLoyaltyReward().trim().isEmpty()) {
            return DEFAULT_REWARD;
        }
        return tenant.getLoyaltyReward().trim();
    }

    private List<LoyaltyPrograms.Program> programsOf(Tenant tenant) {
        return LoyaltyPrograms.read(tenant == null ? null : tenant.getLoyaltyPrograms(), tenant);
    }

    private LoyaltyPrograms.Program requireProgram(Tenant tenant, String programId, String month) {
        LoyaltyPrograms.Program program = LoyaltyPrograms.select(programsOf(tenant), programId, month);
        if (program == null) {
            throw new IllegalArgumentException("Choose a stamp collection.");
        }
        return program;
    }

    private static void requireOpen(LoyaltyPrograms.Program program, String month) {
        if (!LoyaltyPrograms.openIn(program, month)) {
            throw new IllegalArgumentException("This stamp collection is for " + program.month + ".");
        }
    }

    private static String cardMonth(LoyaltyPrograms.Program program, String currentMonth) {
        if (program.month != null && !program.month.trim().isEmpty()) {
            return program.month.trim();
        }
        return currentMonth;
    }

    private int balance(Tenant tenant, Lead lead, LoyaltyPrograms.Program program, String month) {
        if (lead == null || lead.getWaUser() == null) {
            return 0;
        }
        LoyaltyCard card = loyaltyCardRepository
                .findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                        tenant.getId(), lead.getWaUser(), program.id, cardMonth(program, month))
                .orElse(null);
        return card == null ? 0 : Math.max(0, card.getStamps());
    }

    private LoyaltyCard cardRow(Tenant tenant, Lead lead, LoyaltyPrograms.Program program, String month) {
        String yearMonth = cardMonth(program, month);
        LoyaltyCard card = loyaltyCardRepository
                .findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                        tenant.getId(), lead.getWaUser(), program.id, yearMonth)
                .orElse(null);
        if (card != null) {
            return card;
        }
        card = new LoyaltyCard();
        card.setTenantId(tenant.getId());
        card.setWaUser(lead.getWaUser());
        card.setProgramId(program.id);
        card.setYearMonth(yearMonth);
        card.setStamps(0);
        return card;
    }

    private Map<String, Object> finish(Tenant tenant, Lead lead, String programId, String message, boolean notify) {
        String notifyError = notify ? notifyCustomer(tenant, lead.getWaUser(), message) : "";
        Map<String, Object> out = card(tenant, lead, programId);
        out.put("message", message);
        if (!notifyError.isEmpty()) {
            out.put("notifyError", notifyError);
        }
        return out;
    }

    private static int stampsOf(Lead lead) {
        if (lead == null || lead.getLoyaltyStamps() == null) {
            return 0;
        }
        return Math.max(0, lead.getLoyaltyStamps().intValue());
    }

    private Lead requireLead(Tenant tenant, String waUser) {
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
        if (lead == null) {
            throw new IllegalArgumentException("Lead not found");
        }
        return lead;
    }

    private String notifyCustomer(Tenant tenant, String waUser, String message) {
        try {
            conversationService.staffReply(tenant, waUser, message);
            return "";
        } catch (RuntimeException ex) {
            return ex.getMessage() == null ? "Could not send the stamp message." : ex.getMessage();
        }
    }
}
