package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.WalletProperties;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyCard;
import com.clinicbot.domain.LoyaltyStamp;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.PromotionCategory;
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

/** Stamp card on a customer record. The customer redeems a full card in chat; it then moves to history as redeemed. */
@Service
public class LoyaltyService {

    static final String DEFAULT_NAME = "Stamp card";
    static final int DEFAULT_GOAL = 10;
    static final String DEFAULT_REWARD = "a reward";

    private final LeadRepository leadRepository;
    private final LoyaltyStampRepository loyaltyStampRepository;
    private final LoyaltyCardRepository loyaltyCardRepository;
    private final TenantRepository tenantRepository;
    private final PromotionRepository promotionRepository;
    private final ConversationService conversationService;
    private final TransactionTemplate tx;
    // Wallet stamp card (optional setters keep existing tests constructing directly).
    private WalletSyncService walletSyncService;
    private WalletTokenService walletTokenService;
    private WalletProperties walletProperties;
    private AppProperties appProperties;
    private StampPromoIntentService stampPromoIntentService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWalletSyncService(WalletSyncService walletSyncService) {
        this.walletSyncService = walletSyncService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWalletTokenService(WalletTokenService walletTokenService) {
        this.walletTokenService = walletTokenService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWalletProperties(WalletProperties walletProperties) {
        this.walletProperties = walletProperties;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAppProperties(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStampPromoIntentService(StampPromoIntentService stampPromoIntentService) {
        this.stampPromoIntentService = stampPromoIntentService;
    }

    /**
     * Promo activated/deactivated/edited: push the new status (active /
     * inactive / expired) to every issued pass for that promotion so an
     * existing Apple/Google pass does not keep looking usable. Best-effort.
     */
    public void syncPromotionCards(Tenant tenant, Promotion promo) {
        if (tenant == null || tenant.getId() == null || promo == null || promo.getId() == null
                || walletSyncService == null) {
            return;
        }
        try {
            java.util.Set<String> programIds = new java.util.HashSet<String>();
            for (LoyaltyPrograms.Program program : savedPrograms(tenant)) {
                if (String.valueOf(promo.getId()).equals(
                        program.promotionId == null ? "" : program.promotionId.trim())) {
                    programIds.add(program.id);
                }
            }
            if (programIds.isEmpty()) {
                return;
            }
            java.util.Set<String> seen = new java.util.HashSet<String>();
            for (LoyaltyCard row : loyaltyCardRepository.findByTenantIdOrderByIdDesc(tenant.getId())) {
                String programId = baseProgramId(row.getProgramId());
                if (!programIds.contains(programId) || "removed".equals(row.getStatus())
                        || !seen.add(row.getWaUser() + "|" + programId)) {
                    continue;
                }
                Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), row.getWaUser())
                        .orElse(null);
                if (lead != null) {
                    syncWallet(tenant, lead, programId);
                }
            }
        } catch (RuntimeException ignored) {
            // Pass sync is best-effort; the promo change is already saved.
        }
    }

    /** Push the new balance to issued Apple/Google passes; never fails the stamp. */
    private void syncWallet(Tenant tenant, Lead lead, String programId) {
        if (walletSyncService == null) {
            return;
        }
        try {
            walletSyncService.syncAsync(tenant, lead, card(tenant, lead, programId));
        } catch (RuntimeException ignored) {
            // Pass sync is best-effort; the stamp row is already saved.
        }
    }

    /**
     * Chat Add-to-Wallet line, only when a platform is really configured so
     * customers are never sent to a dead pass. Signed landing link, 30 days.
     */
    String walletLine(Tenant tenant, Lead lead, String programId, Long cardId, String locale) {
        if (tenant != null && tenant.getWalletSendEnabled() != null && !tenant.getWalletSendEnabled().booleanValue()) {
            return "";
        }
        if (walletTokenService == null || walletProperties == null
                || !walletTokenService.configured() || !walletProperties.anyConfigured()
                || tenant == null || lead == null || programId == null) {
            return "";
        }
        try {
            String token = walletTokenService.sign(WalletTokenService.PURPOSE_ADD,
                    tenant.getId(), lead.getWaUser(), baseProgramId(programId), cardId,
                    WalletPassService.ADD_TOKEN_TTL_SECONDS);
            String base = appProperties == null ? "https://antcore.ai" : appProperties.getPublicBaseUrl();
            if (base == null || base.trim().isEmpty()) base = "https://antcore.ai";
            base = base.trim();
            if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String platforms = walletProperties.appleConfigured() && walletProperties.googleConfigured()
                    ? "Apple / Google Wallet"
                    : walletProperties.appleConfigured() ? "Apple Wallet" : "Google Wallet";
            String label = "ms".equals(locale) ? "Tambah kad setem ke " + platforms + ": "
                    : "zh".equals(locale) ? "把印章卡加入 " + platforms + "："
                    : "Add your stamp card to " + platforms + ": ";
            return "\n" + label + base + "/wallet/" + token;
        } catch (RuntimeException ex) {
            return "";
        }
    }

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
        List<LoyaltyPrograms.Program> programs = applyPromotionGoals(tenant, LoyaltyPrograms.parseSave(raw));
        // Keep each promo's Wallet design colour when the client payload omits it.
        List<LoyaltyPrograms.Program> existing = LoyaltyPrograms.saved(tenant.getLoyaltyPrograms());
        for (LoyaltyPrograms.Program program : programs) {
            for (LoyaltyPrograms.Program old : existing) {
                if (program.id.equals(old.id)
                        || (!program.promotionId.isEmpty() && program.promotionId.equals(old.promotionId))) {
                    if ("navy".equals(LoyaltyPrograms.color(program.color))) {
                        program.color = LoyaltyPrograms.color(old.color);
                    }
                    break;
                }
            }
        }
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

    /**
     * Promo is the single source for a stamp card. Saving a stamp promo creates or
     * updates its linked collection (name/goal/reward) so Wallet, Chatbot and staff
     * scan all tally; changing it away from stamp removes the collection.
     */
    public void syncPromotionProgram(Tenant tenant, Promotion promo) {
        if (tenant == null || promo == null || promo.getId() == null) {
            return;
        }
        List<LoyaltyPrograms.Program> programs =
                new ArrayList<LoyaltyPrograms.Program>(LoyaltyPrograms.saved(tenant.getLoyaltyPrograms()));
        String promoId = String.valueOf(promo.getId());
        LoyaltyPrograms.Program linked = null;
        for (int i = 0; i < programs.size(); i++) {
            if (promoId.equals(programs.get(i).promotionId)) {
                linked = programs.get(i);
                break;
            }
        }
        boolean stamp = "stamp".equals(promo.getCategory());
        if (!stamp) {
            if (linked == null) {
                return;
            }
            programs.remove(linked);
        } else {
            if (linked == null) {
                linked = new LoyaltyPrograms.Program();
                linked.id = "p" + promoId;
                if (linked.id.length() > 32) {
                    linked.id = linked.id.substring(0, 32);
                }
                linked.promotionId = promoId;
                linked.month = "";
                linked.reward = DEFAULT_REWARD;
                programs.add(linked);
            }
            linked.name = promo.getTitle() == null ? linked.name : promo.getTitle().trim();
            linked.event = linked.name;
            if (promo.getStampGoal() != null
                    && promo.getStampGoal().intValue() >= 2 && promo.getStampGoal().intValue() <= 24) {
                linked.goal = promo.getStampGoal().intValue();
            } else if (linked.goal < 2 || linked.goal > 24) {
                linked.goal = DEFAULT_GOAL;
            }
            if (promo.getStampReward() != null && !promo.getStampReward().trim().isEmpty()) {
                linked.reward = promo.getStampReward().trim();
            }
        }
        final List<LoyaltyPrograms.Program> toSave = LoyaltyPrograms.dedupe(programs);
        tx.execute(status -> {
            tenant.setLoyaltyPrograms(toSave.isEmpty() ? null : LoyaltyPrograms.write(toSave));
            if (!toSave.isEmpty()) {
                LoyaltyPrograms.Program first = toSave.get(0);
                tenant.setLoyaltyCardName(first.name);
                tenant.setLoyaltyGoal(Integer.valueOf(first.goal));
                tenant.setLoyaltyReward(first.reward);
            }
            tenantRepository.save(tenant);
            return null;
        });
    }

    /** Wallet reward-design colour for one promo/program; Chatbot + pass use the same. */
    public void setProgramColor(Tenant tenant, String programId, String color) {
        List<LoyaltyPrograms.Program> programs =
                new ArrayList<LoyaltyPrograms.Program>(LoyaltyPrograms.saved(tenant.getLoyaltyPrograms()));
        boolean found = false;
        for (LoyaltyPrograms.Program program : programs) {
            if (programId == null || programId.trim().isEmpty() || programId.trim().equals(program.id)) {
                program.color = LoyaltyPrograms.color(color);
                found = true;
                if (programId != null && !programId.trim().isEmpty()) {
                    break;
                }
            }
        }
        if (!found || programs.isEmpty()) {
            return;
        }
        final List<LoyaltyPrograms.Program> toSave = programs;
        tx.execute(status -> {
            tenant.setLoyaltyPrograms(LoyaltyPrograms.write(toSave));
            tenantRepository.save(tenant);
            return null;
        });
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
        return LoyaltyPrograms.view(applyPromotionGoals(tenant, LoyaltyPrograms.saved(json)), month);
    }

    /** Every stamp card on this customer: active first, then redeemed/expired history, newest first. */
    public List<Map<String, Object>> cards(Tenant tenant, Lead lead) {
        lead = effectiveLead(tenant, lead);
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        List<LoyaltyPrograms.Program> programs = savedPrograms(tenant);
        List<LoyaltyCard> storedAll = lead == null || lead.getWaUser() == null || tenant == null
                ? new ArrayList<LoyaltyCard>()
                : loyaltyCardRepository.findByTenantIdAndWaUserOrderByIdAsc(tenant.getId(), lead.getWaUser());
        List<LoyaltyCard> stored = new ArrayList<LoyaltyCard>();
        for (int i = 0; i < storedAll.size(); i++) {
            LoyaltyCard row = storedAll.get(i);
            if ("removed".equals(row.getStatus())) {
                continue;
            }
            // Legacy synthetic "default" card from before real stamp events existed:
            // once the company has real programs it is a leftover, not a second card.
            if (!programs.isEmpty() && "default".equals(baseProgramId(row.getProgramId()))) {
                continue;
            }
            stored.add(row);
        }
        Map<String, Instant> legacyRedeemedAt = legacyRedeemedAt(tenant, lead);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            String yearMonth = cardMonth(program, month);
            // A fresh active card (added again after redeem/expire) wins over the
            // redeemed/expired row for the same program+month, which stays in history.
            LoyaltyCard match = activeCardRow(tenant, lead, program, month);
            if (match == null) {
                for (int c = 0; c < stored.size(); c++) {
                    LoyaltyCard row = stored.get(c);
                    if (program.id.equals(row.getProgramId()) && yearMonth.equals(row.getYearMonth())) {
                        match = row;
                    }
                }
            }
            if (match == null) {
                continue;
            }
            seen.add(match.getProgramId() + "|" + match.getYearMonth());
            Map<String, Object> view = card(tenant, lead, program.id);
            view.put("cardId", match.getId());
            view.put("month", match.getYearMonth());
            view.put("stamps", Integer.valueOf(Math.max(0, match.getStamps())));
            rows.add(view);
        }
        for (int c = 0; c < stored.size(); c++) {
            LoyaltyCard row = stored.get(c);
            if (seen.contains(row.getProgramId() + "|" + row.getYearMonth())) {
                continue;
            }
            rows.add(storedCardView(tenant, programs, row, month, legacyRedeemedAt));
        }
        java.util.Collections.sort(rows, new java.util.Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                int rank = statusRank(String.valueOf(a.get("status"))) - statusRank(String.valueOf(b.get("status")));
                if (rank != 0) {
                    return rank;
                }
                int byMonth = String.valueOf(b.get("month")).compareTo(String.valueOf(a.get("month")));
                if (byMonth != 0) {
                    return byMonth;
                }
                Instant at = a.get("redeemedAt") instanceof Instant ? (Instant) a.get("redeemedAt") : null;
                Instant bt = b.get("redeemedAt") instanceof Instant ? (Instant) b.get("redeemedAt") : null;
                if (at == null && bt == null) return 0;
                if (at == null) return 1;
                if (bt == null) return -1;
                return bt.compareTo(at);
            }
        });
        // Legacy duplicate active cards for one program: show the most recent only, keep the data.
        List<Map<String, Object>> distinct = new ArrayList<Map<String, Object>>();
        java.util.Set<String> activeSeen = new java.util.HashSet<String>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            if ("active".equals(String.valueOf(row.get("status")))) {
                String promotionId = String.valueOf(row.get("promotionId"));
                String key = promotionId == null || promotionId.trim().isEmpty() || "null".equals(promotionId)
                        ? "name:" + String.valueOf(row.get("event")).trim().toLowerCase()
                        : "promo:" + promotionId.trim();
                if (!activeSeen.add(key)) {
                    continue;
                }
            }
            distinct.add(row);
        }
        return distinct;
    }

    private static int statusRank(String status) {
        return "active".equals(status) ? 0 : 1;
    }

    /** Redeem timestamps for legacy claimed cards, from their redeem stamp events. */
    private Map<String, Instant> legacyRedeemedAt(Tenant tenant, Lead lead) {
        Map<String, Instant> out = new LinkedHashMap<String, Instant>();
        if (tenant == null || lead == null || lead.getWaUser() == null) {
            return out;
        }
        List<LoyaltyStamp> events = loyaltyStampRepository.findByTenantIdAndWaUserOrderByCreatedAtDesc(
                tenant.getId(), lead.getWaUser());
        for (int i = 0; i < events.size(); i++) {
            LoyaltyStamp event = events.get(i);
            if ("redeem".equals(event.getKind())) {
                String key = event.getProgramId() + "|" + event.getYearMonth();
                if (!out.containsKey(key)) {
                    out.put(key, event.getCreatedAt());
                }
            }
        }
        return out;
    }

    /** A stored card whose program/month is no longer current: history view. */
    private Map<String, Object> storedCardView(Tenant tenant, List<LoyaltyPrograms.Program> programs, LoyaltyCard row,
                                               String month, Map<String, Instant> legacyRedeemedAt) {
        LoyaltyPrograms.Program program = null;
        for (int i = 0; i < programs.size(); i++) {
            if (programs.get(i).id.equals(baseProgramId(row.getProgramId()))) {
                program = programs.get(i);
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("cardId", row.getId());
        out.put("id", row.getProgramId());
        out.put("name", program == null ? DEFAULT_NAME : program.name);
        out.put("event", program == null ? DEFAULT_NAME : label(program));
        out.put("promotionId", program == null || program.promotionId == null ? "" : program.promotionId);
        out.put("goal", Integer.valueOf(program == null ? Math.max(1, row.getStamps()) : program.goal));
        out.put("reward", program == null ? DEFAULT_REWARD : program.reward);
        out.put("color", program == null ? "navy" : LoyaltyPrograms.color(program.color));
        out.put("month", row.getYearMonth());
        String status = isRedeemedStatus(row.getStatus()) ? "redeemed"
                : cardStatus(tenant, program, row, month);
        out.put("open", Boolean.valueOf("active".equals(status)));
        out.put("stamps", Integer.valueOf(Math.max(0, row.getStamps())));
        out.put("status", status);
        out.put("full", Boolean.FALSE);
        Instant redeemedAt = row.getRedeemedAt();
        if (redeemedAt == null && "redeemed".equals(status)) {
            redeemedAt = legacyRedeemedAt.get(row.getProgramId() + "|" + row.getYearMonth());
        }
        out.put("redeemedAt", redeemedAt);
        out.put("redeemedSource", row.getRedeemedSource() == null ? "" : row.getRedeemedSource());
        out.put("expiredAt", "expired".equals(status) ? expiredAt(tenant, program, row.getYearMonth()) : null);
        return out;
    }

    /** Puts one existing stamp event on a customer. A second apply leaves the stamps as they are. */
    public Map<String, Object> apply(Tenant tenant, String waUser, String programId) {
        Lead lead = effectiveLead(tenant, requireLead(tenant, waUser));
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = savedProgram(tenant, programId);
        if (program == null) {
            throw new IllegalArgumentException("Choose a stamp event.");
        }
        requireOpen(program, month);
        requirePromotionJoinable(tenant, program);
        // One active card per customer per program, whatever the month: reuse it.
        LoyaltyCard existing = activeCardRow(tenant, lead, program, month);
        boolean alreadyActive = existing != null;
        if (!alreadyActive) {
            tx.execute(status -> {
                loyaltyCardRepository.save(newActiveCardRow(tenant, lead, program, month));
                return null;
            });
        }
        syncWallet(tenant, lead, program.id);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("alreadyActive", Boolean.valueOf(alreadyActive));
        out.put("cards", cards(tenant, lead));
        out.put("events", events(tenant));
        return out;
    }

    /**
     * Staff removes one ACTIVE stamp card record for this customer. Soft-delete:
     * status becomes "removed", the row stays for audit but never shows again.
     * History (redeemed/expired) is read-only and can never be removed.
     * Tenant + customer scoped; idempotent for an already-removed card.
     */
    public Map<String, Object> removeCard(Tenant tenant, String waUser, Long cardId,
                                          String programId, String month) {
        Lead lead = effectiveLead(tenant, requireLead(tenant, waUser));
        List<LoyaltyCard> stored = loyaltyCardRepository
                .findByTenantIdAndWaUserOrderByIdAsc(tenant.getId(), lead.getWaUser());
        LoyaltyCard target = null;
        for (int i = 0; i < stored.size(); i++) {
            LoyaltyCard row = stored.get(i);
            if (cardId != null) {
                if (cardId.equals(row.getId())) {
                    target = row;
                }
            } else if (programId != null && programId.trim().equals(row.getProgramId())
                    && (month == null || month.trim().isEmpty() || month.trim().equals(row.getYearMonth()))) {
                target = row;
            }
        }
        if (target == null) {
            throw new IllegalArgumentException("Stamp card not found.");
        }
        final LoyaltyCard removed = target;
        boolean alreadyRemoved = "removed".equals(removed.getStatus());
        if (!alreadyRemoved) {
            LoyaltyPrograms.Program program = savedProgram(tenant, baseProgramId(removed.getProgramId()));
            String status = cardStatus(tenant, program, removed, LoyaltyPrograms.thisMonth(Instant.now()));
            if (!"active".equals(status)) {
                throw new IllegalArgumentException(
                        "Stamp card history cannot be deleted. Only active stamp cards can be removed.");
            }
        }
        if (!alreadyRemoved) {
            tx.execute(status -> {
                removed.setStatus("removed");
                loyaltyCardRepository.save(removed);
                LoyaltyStamp event = new LoyaltyStamp();
                event.setTenantId(tenant.getId());
                event.setWaUser(lead.getWaUser());
                event.setStampsAfter(Math.max(0, removed.getStamps()));
                event.setProgramId(removed.getProgramId());
                event.setYearMonth(removed.getYearMonth());
                event.setKind("remove");
                loyaltyStampRepository.save(event);
                return null;
            });
        }
        if (walletSyncService != null) {
            Map<String, Object> removedView = new LinkedHashMap<String, Object>();
            removedView.put("id", baseProgramId(removed.getProgramId()));
            removedView.put("cardId", removed.getId());
            removedView.put("stamps", Integer.valueOf(Math.max(0, removed.getStamps())));
            removedView.put("goal", Integer.valueOf(Math.max(1, removed.getStamps())));
            removedView.put("status", "removed");
            removedView.put("event", DEFAULT_NAME);
            removedView.put("reward", "");
            walletSyncService.syncAsync(tenant, lead, removedView);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("removed", Boolean.TRUE);
        out.put("alreadyRemoved", Boolean.valueOf(alreadyRemoved));
        out.put("cardId", removed.getId());
        out.put("cards", cards(tenant, lead));
        out.put("events", events(tenant));
        return out;
    }

    /**
     * Joining is only allowed while the linked stamp promotion is active and
     * inside its start/end dates (Asia/Kuala_Lumpur). Programs with no linked
     * promotion (legacy/default) keep their previous behaviour.
     */
    private void requirePromotionJoinable(Tenant tenant, LoyaltyPrograms.Program program) {
        if (tenant == null || tenant.getId() == null || program == null) {
            return;
        }
        Promotion promo = promotionFor(tenant, program);
        if (promo == null && (program.promotionId == null || program.promotionId.trim().isEmpty())) {
            // Legacy duplicate program rows may lack promotionId; the promo
            // title is the single source, so an exact title match still guards.
            String title = label(program) == null ? "" : label(program).trim();
            if (!title.isEmpty()) {
                List<Promotion> promos = promotionRepository
                        .findByTenantIdOrderByCreatedAtDesc(tenant.getId());
                if (promos != null) {
                    for (int i = 0; i < promos.size(); i++) {
                        Promotion candidate = promos.get(i);
                        if (candidate != null && candidate.getTitle() != null
                                && title.equalsIgnoreCase(candidate.getTitle().trim())
                                && PromotionCategory.STAMP.equals(candidate.getCategory())) {
                            promo = candidate;
                            break;
                        }
                    }
                }
            }
        }
        if (promo == null) {
            return;
        }
        LocalDate today = LocalDate.now(LoyaltyPrograms.ZONE);
        if (!promo.isActive() || !PromotionCategory.STAMP.equals(promo.getCategory())) {
            throw new IllegalArgumentException("This stamp promotion is not available.");
        }
        if (promo.getStartsOn() != null && today.isBefore(promo.getStartsOn())) {
            throw new IllegalArgumentException(
                    "This stamp promotion starts on " + promo.getStartsOn()
                            + " — you can join from that day.");
        }
        if (promo.getEndsOn() != null && today.isAfter(promo.getEndsOn())) {
            throw new IllegalArgumentException(
                    "This stamp promotion ended on " + promo.getEndsOn() + ".");
        }
    }

    private LoyaltyPrograms.Program savedProgram(Tenant tenant, String programId) {
        if (programId == null || programId.trim().isEmpty()) {
            return null;
        }
        List<LoyaltyPrograms.Program> programs = savedPrograms(tenant);
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            if (programId.trim().equals(program.id)) {
                return program;
            }
        }
        return null;
    }

    public Map<String, Object> card(Tenant tenant, Lead lead, String programId) {
        lead = effectiveLead(tenant, lead);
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
        LoyaltyCard stored = storedCard(tenant, lead, program, month);
        out.put("cardId", stored == null ? null : stored.getId());
        Instant redeemedAt = stored == null ? null : stored.getRedeemedAt();
        if (redeemedAt == null && "redeemed".equals(status)) {
            redeemedAt = legacyRedeemedAt(tenant, lead).get(program.id + "|" + cardMonth(program, month));
        }
        out.put("redeemedAt", redeemedAt);
        out.put("redeemedSource", stored == null || stored.getRedeemedSource() == null ? "" : stored.getRedeemedSource());
        out.put("expiredAt", "expired".equals(status)
                ? expiredAt(tenant, program, stored == null ? cardMonth(program, month) : stored.getYearMonth()) : null);
        return out;
    }

    /**
     * The stamp row is saved on its own. The customer note is sent after that,
     * so a WhatsApp failure cannot roll the stamp back or turn into a 500.
     */
    public Map<String, Object> stamp(Tenant tenant, String waUser, String programId, boolean notify) {
        Lead requested = requireLead(tenant, waUser);
        Lead lead = effectiveLead(tenant, requested);
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = requireProgram(tenant, programId, month);
        requireOpen(program, month);
        int next = tx.execute(status -> {
            LoyaltyCard card = cardRow(tenant, lead, program, month);
            String cardState = cardStatus(tenant, program, card, month);
            if ("redeemed".equals(cardState)) {
                throw new IllegalArgumentException("This stamp card is redeemed.");
            }
            if ("expired".equals(cardState)) {
                throw new IllegalArgumentException("This stamp card has expired.");
            }
            if (!"active".equals(cardState)) {
                throw new IllegalArgumentException("This stamp promotion is not active.");
            }
            int updated = addStamp(card.getStamps(), program.goal);
            card.setStamps(updated);
            loyaltyCardRepository.save(card);
            lead.setLoyaltyStamps(Integer.valueOf(updated));
            leadRepository.save(lead);
            LoyaltyStamp event = new LoyaltyStamp();
            event.setTenantId(tenant.getId());
            event.setWaUser(lead.getWaUser());
            event.setCustomerId(lead.getCustomerId());
            event.setStampsAfter(updated);
            event.setProgramId(program.id);
            event.setYearMonth(card.getYearMonth());
            event.setKind("stamp");
            loyaltyStampRepository.save(event);
            return Integer.valueOf(updated);
        }).intValue();
        syncWallet(tenant, lead, program.id);
        String message = stampMessage(label(program), next, program.goal, program.reward);
        return finish(tenant, requested, program.id, message, notify);
    }

    public Map<String, Object> redeem(Tenant tenant, String waUser, String programId, boolean notify) {
        return redeem(tenant, waUser, programId, notify, "staff");
    }

    public Map<String, Object> redeem(Tenant tenant, String waUser, String programId, boolean notify, String source) {
        Lead requested = requireLead(tenant, waUser);
        Lead lead = effectiveLead(tenant, requested);
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LoyaltyPrograms.Program program = requireProgram(tenant, programId, month);
        requireOpen(program, month);
        final boolean[] already = new boolean[1];
        tx.execute(status -> {
            LoyaltyCard card = cardRow(tenant, lead, program, month);
            if ("redeemed".equals(cardStatus(tenant, program, card, month))) {
                already[0] = true;
                return null;
            }
            String redeemState = cardStatus(tenant, program, card, month);
            if ("expired".equals(redeemState)) {
                throw new IllegalArgumentException("This stamp card has expired.");
            }
            if (!"active".equals(redeemState)) {
                throw new IllegalArgumentException("This stamp promotion is not active.");
            }
            if (card.getStamps() < program.goal) {
                throw new IllegalArgumentException("The card is not full yet.");
            }
            card.setStatus("redeemed");
            card.setRedeemedAt(Instant.now());
            card.setRedeemedSource(source == null || source.trim().isEmpty() ? "staff" : source.trim());
            loyaltyCardRepository.save(card);
            leadRepository.save(lead);
            LoyaltyStamp event = new LoyaltyStamp();
            event.setTenantId(tenant.getId());
            event.setWaUser(lead.getWaUser());
            event.setStampsAfter(program.goal);
            event.setProgramId(program.id);
            event.setYearMonth(card.getYearMonth());
            event.setKind("redeem");
            loyaltyStampRepository.save(event);
            return null;
        });
        syncWallet(tenant, lead, program.id);
        String message = label(program) + (already[0] ? " is already redeemed." : " is redeemed.");
        return finish(tenant, requested, program.id, message, notify);
    }

    /** The customer asked to redeem. A full active card becomes redeemed and moves to history. */
    public String customerRedeem(Tenant tenant, Lead lead) {
        return customerRedeem(tenant, lead, "en");
    }

    public String customerRedeem(Tenant tenant, Lead lead, String locale) {
        List<Map<String, Object>> enrolled = cards(tenant, lead);
        if (enrolled.isEmpty()) {
            return noCardReply(locale);
        }
        Map<String, Object> full = null;
        Map<String, Object> active = null;
        boolean redeemed = false;
        boolean inactive = false;
        for (int i = 0; i < enrolled.size(); i++) {
            Map<String, Object> row = enrolled.get(i);
            if (Boolean.TRUE.equals(row.get("full")) && full == null) {
                full = row;
            }
            if ("active".equals(String.valueOf(row.get("status"))) && active == null) {
                active = row;
            }
            if ("redeemed".equals(String.valueOf(row.get("status")))) {
                redeemed = true;
            }
            if ("inactive".equals(String.valueOf(row.get("status")))) {
                inactive = true;
            }
        }
        if (full != null) {
            redeem(tenant, lead.getWaUser(), String.valueOf(full.get("id")), false, "customer_message");
            return redeemedReply(locale, String.valueOf(full.get("event")), String.valueOf(full.get("reward")))
                    + walletLine(tenant, lead, String.valueOf(full.get("id")),
                            full.get("cardId") instanceof Number
                                    ? Long.valueOf(((Number) full.get("cardId")).longValue()) : null,
                            locale);
        }
        if (active != null) {
            return notFullReply(locale, active);
        }
        if (inactive) {
            return inactiveReply(locale);
        }
        if (redeemed) {
            return alreadyRedeemedReply(locale);
        }
        return expiredReply(locale);
    }

    static String redeemedReply(String locale, String name, String reward) {
        if ("ms".equals(locale)) {
            return "Siap! Kad setem " + name + " anda telah ditebus. Ganjaran anda: " + reward
                    + ". Kad ini kini dalam sejarah kad setem anda.";
        }
        if ("zh".equals(locale)) {
            return "好了！您的" + name + "印章卡已兑换。您的奖励：" + reward + "。这张卡已移入您的印章卡记录。";
        }
        return "Done! Your " + name + " stamp card is redeemed. Your reward: " + reward
                + ". The card is now in your stamp card history.";
    }

    static String alreadyRedeemedReply(String locale) {
        if ("ms".equals(locale)) {
            return "Kad setem itu telah ditebus dan berada dalam sejarah kad setem anda.";
        }
        if ("zh".equals(locale)) {
            return "这张印章卡已经兑换过了，已在您的印章卡记录里。";
        }
        return "That stamp card is already redeemed and is in your stamp card history.";
    }

    static String noCardReply(String locale) {
        if ("ms".equals(locale)) {
            return "Anda belum mempunyai kad setem.";
        }
        if ("zh".equals(locale)) {
            return "您还没有印章卡。";
        }
        return "You do not have a stamp card yet.";
    }

    static String expiredReply(String locale) {
        if ("ms".equals(locale)) {
            return "Kad setem itu telah tamat tempoh.";
        }
        if ("zh".equals(locale)) {
            return "这张印章卡已经过期了。";
        }
        return "That stamp card has expired.";
    }

    static String inactiveReply(String locale) {
        if ("ms".equals(locale)) {
            return "Promosi setem itu tidak aktif buat masa ini.";
        }
        if ("zh".equals(locale)) {
            return "这个印章优惠目前未启用。";
        }
        return "That stamp promotion is not active right now.";
    }

    static String notFullReply(String locale, Map<String, Object> active) {
        String name = active.get("event") == null ? "Stamp card" : String.valueOf(active.get("event"));
        int stamps = number(active.get("stamps"));
        int goal = number(active.get("goal"));
        int left = Math.max(0, goal - stamps);
        String lines = name + "\n" + chops(stamps, goal) + "\n" + stamps + " of " + goal + ".";
        if ("ms".equals(locale)) {
            return lines + "\nLagi " + left + " setem untuk penuh. Taip tebus apabila kad penuh.";
        }
        if ("zh".equals(locale)) {
            return lines + "\n还差 " + left + " 个印章就满了。满卡后回复“兑换”即可。";
        }
        return lines + "\n" + left + " more stamp" + (left == 1 ? "" : "s") + " to go. Say redeem when the card is full.";
    }

    /** A hello only mentions stamp events that are still active, with the card chops. */
    public String statusForCustomer(Tenant tenant, Lead lead) {
        List<Map<String, Object>> active = activeCards(cards(tenant, lead));
        String lines = statusLines(active);
        if (!lines.isEmpty() && !active.isEmpty()) {
            Map<String, Object> first = active.get(0);
            lines += walletLine(tenant, lead, String.valueOf(first.get("id")),
                    first.get("cardId") instanceof Number
                            ? Long.valueOf(((Number) first.get("cardId")).longValue()) : null,
                    tenant == null ? "en" : tenant.getLocale());
        }
        return lines;
    }

    /**
     * Deterministic stamp-card chat handler. Triggers: "stamp card",
     * "my reward", a stamp promo name (e.g. "Aqua Shine promo"), and
     * "join ..." for those. Returns null when the message is not a stamp
     * trigger so normal bot flow continues. Shows active stamp promos with
     * join instruction or the customer's progress, plus an Add-to-Wallet
     * link only when Apple/Google Wallet is really configured.
     */
    public String customerStampReply(Tenant tenant, Lead lead, String text, String locale) {
        if (tenant == null || text == null || wantsRedeem(text)) {
            return null;
        }
        String classified = ReplyIntent.classify(text);
        if (ReplyIntent.COMPLAINT.equals(classified) || ReplyIntent.HANDOVER.equals(classified)
                || isBookingSlotAsk(text)) {
            return null;
        }
        List<LoyaltyPrograms.Program> programs = activeStampPrograms(tenant);
        List<LoyaltyPrograms.Program> matched = matchedStampPrograms(tenant, programs, text);
        boolean generic = ReplyIntent.isStampPromoAsk(text);
        boolean join = isStampJoinAsk(text, generic, matched);
        if (!generic && matched.isEmpty() && !join) {
            // A named stamp promo that is expired/inactive gets a plain
            // unavailable answer, not an LLM guess.
            if (!matchedStampPrograms(tenant,
                    LoyaltyPrograms.dedupe(savedPrograms(tenant)), text).isEmpty()) {
                return stampPick(locale,
                        "That stamp card promotion is not available right now.",
                        "Promosi kad setem itu tidak tersedia buat masa ini.",
                        "该印章卡活动目前不可用。");
            }
            // Structured LLM fallback for paraphrases keyword/fuzzy missed.
            // It only labels intent/action/promo; the action below stays
            // deterministic and the model's words never reach the customer.
            StampPromoIntentService.Result intent = llmStampIntent(programs, text);
            if (intent == null || !intent.isStampPromo()) {
                return null;
            }
            if (intent.promoName != null && !intent.promoName.trim().isEmpty()) {
                matched = matchedStampPrograms(tenant, programs, intent.promoName);
                if (matched.isEmpty()) {
                    return null;
                }
            }
            generic = true;
            join = intent.isJoin();
        }
        if (programs.isEmpty()) {
            return stampPick(locale,
                    "No stamp card promotion is available right now. Our team can tell you when the next one starts.",
                    "Tiada promosi kad setem buat masa ini. Pasukan kami boleh beritahu apabila promosi seterusnya bermula.",
                    "目前没有进行中的印章卡活动。下一轮活动开始时，我们的团队可以通知您。");
        }
        List<LoyaltyPrograms.Program> selected = matched.isEmpty() ? programs : matched;
        if (join) {
            LoyaltyPrograms.Program target = selected.size() == 1 ? selected.get(0) : null;
            if (target == null) {
                return stampListReply(tenant, lead, selected, locale,
                        stampPick(locale,
                                "Which stamp card would you like to join? Reply join + the promo name.",
                                "Kad setem yang mana anda mahu sertai? Balas join + nama promosi.",
                                "您想加入哪一张印章卡？请回复 join + 活动名称。"));
            }
            Promotion promo = promotionFor(tenant, target);
            LocalDate today = LocalDate.now(LoyaltyPrograms.ZONE);
            if (promo != null && promo.getStartsOn() != null && promo.getStartsOn().isAfter(today)) {
                return stampListReply(tenant, lead, selected, locale,
                        stampPick(locale,
                                "This stamp card starts on " + promo.getStartsOn() + ". You can join from that day.",
                                "Kad setem ini bermula pada " + promo.getStartsOn() + ". Anda boleh sertai mulai hari itu.",
                                "这张印章卡将于 " + promo.getStartsOn() + " 开始，届时即可加入。"));
            }
            if (lead == null || lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()) {
                return stampListReply(tenant, lead, selected, locale, null);
            }
            try {
                Map<String, Object> out = apply(tenant, lead.getWaUser(), target.id);
                boolean already = Boolean.TRUE.equals(out.get("alreadyActive"));
                return stampListReply(tenant, lead, selected, locale,
                        already
                                ? stampPick(locale, "You are already on this stamp card.",
                                        "Anda sudah menyertai kad setem ini.", "您已经加入这张印章卡了。")
                                : stampPick(locale, "You have joined this stamp card.",
                                        "Anda telah menyertai kad setem ini.", "您已加入这张印章卡。"));
            } catch (RuntimeException ex) {
                return stampPick(locale,
                        "Sorry, this stamp card is not available to join right now. Our team can help you.",
                        "Maaf, kad setem ini tidak boleh disertai buat masa ini. Pasukan kami boleh membantu.",
                        "抱歉，这张印章卡目前无法加入。我们的团队可以协助您。");
            }
        }
        return stampListReply(tenant, lead, selected, locale, null);
    }

    private String stampListReply(Tenant tenant, Lead lead,
                                  List<LoyaltyPrograms.Program> programs, String locale, String intro) {
        Map<String, Map<String, Object>> enrolled = new LinkedHashMap<String, Map<String, Object>>();
        if (lead != null) {
            List<Map<String, Object>> rows = cards(tenant, lead);
            for (int i = 0; i < rows.size(); i++) {
                Map<String, Object> row = rows.get(i);
                if (!"active".equals(String.valueOf(row.get("status")))) {
                    continue;
                }
                enrolled.put("id:" + baseProgramId(String.valueOf(row.get("id"))), row);
                String promotionId = String.valueOf(row.get("promotionId"));
                if (promotionId != null && !promotionId.trim().isEmpty() && !"null".equals(promotionId)) {
                    enrolled.put("promo:" + promotionId.trim(), row);
                }
                enrolled.put("name:" + String.valueOf(row.get("event")).trim().toLowerCase(), row);
            }
        }
        StringBuilder text = new StringBuilder();
        if (intro != null && !intro.trim().isEmpty()) {
            text.append(intro.trim()).append("\n\n");
        }
        boolean anyEnrolled = false;
        int limit = Math.min(programs.size(), 5);
        for (int i = 0; i < limit; i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            Map<String, Object> row = enrolled.get("id:" + program.id);
            if (row == null && program.promotionId != null && !program.promotionId.trim().isEmpty()) {
                row = enrolled.get("promo:" + program.promotionId.trim());
            }
            if (row == null) {
                row = enrolled.get("name:" + label(program).trim().toLowerCase());
            }
            if (i > 0) {
                text.append("\n\n");
            }
            text.append(label(program));
            Promotion promo = promotionFor(tenant, program);
            if (row != null) {
                anyEnrolled = true;
                int stamps = number(row.get("stamps"));
                int goal = number(row.get("goal")) > 0 ? number(row.get("goal")) : program.goal;
                text.append("\n").append(chops(stamps, goal)).append("\n")
                        .append(stamps).append(" of ").append(goal).append(".");
                String reward = rewardText(program);
                if (!reward.isEmpty()) {
                    text.append(" ").append(stampPick(locale, "Reward: ", "Ganjaran: ", "奖励：")).append(reward).append(".");
                }
                if (stamps >= goal) {
                    text.append("\n").append(stampPick(locale,
                            "Your card is full. Reply redeem when you want to use it.",
                            "Kad anda penuh. Balas tebus apabila anda mahu menggunakannya.",
                            "您的卡已满。想使用时回复“兑换”即可。"));
                } else {
                    int left = goal - stamps;
                    text.append("\n").append(stampPick(locale,
                            left + " more stamp" + (left == 1 ? "" : "s") + " to go.",
                            "Lagi " + left + " setem untuk penuh.",
                            "还差 " + left + " 个印章就满了。"));
                }
                Long cardId = row.get("cardId") instanceof Number
                        ? Long.valueOf(((Number) row.get("cardId")).longValue()) : null;
                text.append(walletLine(tenant, lead, program.id, cardId, stampLocale(locale)));
            } else {
                String reward = rewardText(program);
                text.append("\n").append(stampPick(locale,
                        "Collect " + program.goal + " stamps" + (reward.isEmpty() ? "." : " to get " + reward + "."),
                        "Kumpul " + program.goal + " setem" + (reward.isEmpty() ? "." : " untuk dapat " + reward + "."),
                        "集满 " + program.goal + " 个印章" + (reward.isEmpty() ? "。" : "即可获得" + reward + "。")));
                if (promo != null && promo.getDetails() != null && !promo.getDetails().trim().isEmpty()) {
                    String details = promo.getDetails().trim();
                    if (details.length() > 240) {
                        details = details.substring(0, 240).trim() + "...";
                    }
                    text.append("\n").append(details);
                }
                if (promo != null && (promo.getStartsOn() != null || promo.getEndsOn() != null)) {
                    text.append("\n").append(stampPick(locale, "Valid: ", "Sah: ", "有效期："))
                            .append(promo.getStartsOn() == null ? "" : String.valueOf(promo.getStartsOn()))
                            .append(promo.getStartsOn() != null && promo.getEndsOn() != null ? " to " : "")
                            .append(promo.getEndsOn() == null ? "" : String.valueOf(promo.getEndsOn()))
                            .append(".");
                }
                LocalDate today = LocalDate.now(LoyaltyPrograms.ZONE);
                if (promo != null && promo.getStartsOn() != null && promo.getStartsOn().isAfter(today)) {
                    text.append("\n").append(stampPick(locale,
                            "Starts " + promo.getStartsOn() + " — you can join from that day.",
                            "Bermula " + promo.getStartsOn() + " — anda boleh sertai mulai hari itu.",
                            promo.getStartsOn() + " 开始，届时即可加入。"));
                } else {
                    text.append("\n").append(stampPick(locale,
                            "Reply \"join " + label(program) + "\" to join.",
                            "Balas \"join " + label(program) + "\" untuk sertai.",
                            "回复“join " + label(program) + "”即可加入。"));
                }
            }
        }
        if (!walletAvailable(tenant)) {
            text.append("\n\n").append(stampPick(locale,
                    "Apple / Google Wallet pass is not available yet — your stamp card is saved here in chat.",
                    "Pas Apple / Google Wallet belum tersedia — kad setem anda disimpan di sini dalam chat.",
                    "Apple / Google Wallet 通行证尚未开通，您的印章卡会保存在这里的聊天中。"));
        } else if (!anyEnrolled) {
            text.append("\n\n").append(stampPick(locale,
                    "After joining, you can add the card to Apple / Google Wallet.",
                    "Selepas menyertai, anda boleh tambah kad ke Apple / Google Wallet.",
                    "加入后即可把卡加入 Apple / Google Wallet。"));
        }
        return text.toString();
    }

    private boolean walletAvailable(Tenant tenant) {
        if (tenant != null && tenant.getWalletSendEnabled() != null
                && !tenant.getWalletSendEnabled().booleanValue()) {
            return false;
        }
        return walletTokenService != null && walletProperties != null
                && walletTokenService.configured() && walletProperties.anyConfigured();
    }

    /** Stamp programs a customer can see now: open month, promo active and not ended. */
    private List<LoyaltyPrograms.Program> activeStampPrograms(Tenant tenant) {
        String month = LoyaltyPrograms.thisMonth(Instant.now());
        LocalDate today = LocalDate.now(LoyaltyPrograms.ZONE);
        List<LoyaltyPrograms.Program> current = new ArrayList<LoyaltyPrograms.Program>();
        List<LoyaltyPrograms.Program> upcoming = new ArrayList<LoyaltyPrograms.Program>();
        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.dedupe(savedPrograms(tenant));
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            if (!LoyaltyPrograms.openIn(program, month)) {
                continue;
            }
            Promotion promo = promotionFor(tenant, program);
            if (program.promotionId != null && !program.promotionId.trim().isEmpty()) {
                if (promo == null || !promo.isActive()
                        || !PromotionCategory.STAMP.equals(promo.getCategory())
                        || (promo.getEndsOn() != null && promo.getEndsOn().isBefore(today))) {
                    continue;
                }
                if (promo.getStartsOn() != null && promo.getStartsOn().isAfter(today)) {
                    upcoming.add(program);
                    continue;
                }
            }
            current.add(program);
        }
        current.addAll(upcoming);
        return current;
    }

    private Promotion promotionFor(Tenant tenant, LoyaltyPrograms.Program program) {
        if (tenant == null || tenant.getId() == null || program == null
                || program.promotionId == null || program.promotionId.trim().isEmpty()) {
            return null;
        }
        try {
            return promotionRepository.findByIdAndTenantId(
                    Long.valueOf(program.promotionId.trim()), tenant.getId()).orElse(null);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String rewardText(LoyaltyPrograms.Program program) {
        String reward = program == null || program.reward == null ? "" : program.reward.trim();
        return DEFAULT_REWARD.equals(reward) ? "" : reward;
    }

    private static boolean isStampJoinAsk(String text, boolean generic,
                                          List<LoyaltyPrograms.Program> matched) {
        String t = text == null ? "" : text.toLowerCase();
        boolean joinWord = t.contains("join") || t.contains("daftar") || t.contains("sertai")
                || t.contains("sign up") || t.contains("signup") || t.contains("register")
                || t.contains("enroll") || t.contains("enrol") || t.contains("nak masuk")
                || t.contains("加入") || t.contains("参加") || t.contains("报名");
        return joinWord && (generic || !matched.isEmpty()
                || t.contains("promo") || t.contains("promosi") || t.contains("reward")
                || t.contains("setem") || t.contains("cop") || t.contains("优惠"));
    }

    /** A slot booking ask wins over promo wording ("book Aqua promo tomorrow 2pm"). */
    static boolean isBookingSlotAsk(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase();
        boolean booking = t.contains("book") || t.contains("appointment") || t.contains("tempah")
                || t.contains("预约") || t.contains("預訂");
        boolean when = t.contains("tomorrow") || t.contains("today") || t.contains("esok")
                || t.contains("hari ini") || t.contains("明天") || t.contains("今天")
                || t.matches(".*\\b[0-9]{1,2}[:.][0-9]{2}\\s*(am|pm)?\\b.*")
                || t.matches(".*\\b[0-9]{1,2}\\s*(am|pm)\\b.*");
        return booking && when && !ReplyIntent.isStampAsk(text);
    }

    private StampPromoIntentService.Result llmStampIntent(
            List<LoyaltyPrograms.Program> programs, String text) {
        if (stampPromoIntentService == null || programs == null || programs.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < programs.size(); i++) {
            names.add(label(programs.get(i)));
        }
        try {
            return stampPromoIntentService.detect(text, names);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Promo-name match: full name, distinctive words, typo-fuzzy, or buy-free deal type. */
    static List<LoyaltyPrograms.Program> matchedStampPrograms(
            List<LoyaltyPrograms.Program> programs, String text) {
        return matchedStampPrograms(null, null, programs, text);
    }

    List<LoyaltyPrograms.Program> matchedStampPrograms(Tenant tenant,
            List<LoyaltyPrograms.Program> programs, String text) {
        return matchedStampPrograms(this, tenant, programs, text);
    }

    private static List<LoyaltyPrograms.Program> matchedStampPrograms(LoyaltyService self,
            Tenant tenant, List<LoyaltyPrograms.Program> programs, String text) {
        List<LoyaltyPrograms.Program> matched = new ArrayList<LoyaltyPrograms.Program>();
        if (programs == null || text == null) {
            return matched;
        }
        String normalized = normalizeStampText(text);
        String compact = normalized.replace(" ", "");
        java.util.Set<String> textTokens = stampTokens(text);
        boolean buyFree = ReplyIntent.isBuyFreeAsk(text);

        // Searchable text per program: name/event plus promo title/details/reward,
        // so a treatment named only in the promo details still matches.
        List<String> searchable = new ArrayList<String>();
        List<java.util.Set<String>> programTokens = new ArrayList<java.util.Set<String>>();
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            StringBuilder hay = new StringBuilder();
            hay.append(label(program)).append(' ').append(program.name).append(' ')
                    .append(program.event).append(' ').append(program.reward);
            Promotion promo = self == null || tenant == null ? null : self.promotionFor(tenant, program);
            if (promo != null) {
                hay.append(' ').append(promo.getTitle()).append(' ').append(promo.getDetails())
                        .append(' ').append(promo.getStampReward());
            }
            searchable.add(hay.toString());
            programTokens.add(stampTokens(hay.toString()));
        }

        double best = 0;
        double[] scores = new double[programs.size()];
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            String[] names = new String[]{label(program), program.name, program.event};
            double score = 0;
            for (int n = 0; n < names.length; n++) {
                String name = normalizeStampText(names[n]);
                if (!name.isEmpty() && normalized.contains(name)) {
                    score = Math.max(score, 100);
                } else if (!name.isEmpty() && compact.contains(name.replace(" ", ""))) {
                    score = Math.max(score, 95);
                }
            }
            if (buyFree && ReplyIntent.isBuyFreeAsk(searchable.get(i))) {
                score = Math.max(score, 90);
            }
            if (!textTokens.isEmpty()) {
                int hits = 0;
                for (String token : textTokens) {
                    if (fuzzyTokenHit(token, programTokens.get(i), searchable.get(i))) {
                        hits++;
                    }
                }
                if (hits == textTokens.size()) {
                    score = Math.max(score, 80 + hits);
                } else if (hits >= 2 && hits * 2 >= textTokens.size()) {
                    score = Math.max(score, 60 + hits);
                } else if (hits == 1 && textTokens.size() == 1) {
                    String only = textTokens.iterator().next();
                    // One distinctive word ("Aqua", "Oligio") only when it
                    // points at exactly one active promo.
                    int owners = 0;
                    for (int j = 0; j < programs.size(); j++) {
                        if (fuzzyTokenHit(only, programTokens.get(j), searchable.get(j))) {
                            owners++;
                        }
                    }
                    if (owners == 1 && (only.length() >= 4 || isCjk(only))) {
                        score = Math.max(score, 70);
                    }
                }
            }
            scores[i] = score;
            best = Math.max(best, score);
        }
        if (best < 60) {
            return matched;
        }
        for (int i = 0; i < programs.size(); i++) {
            if (scores[i] >= best - 0.01) {
                matched.add(programs.get(i));
            }
        }
        return matched;
    }

    private static boolean isCjk(String token) {
        return token != null && token.matches(".*[\\u4e00-\\u9fff].*");
    }

    /** Exact, prefix, CJK substring, or small-typo token match. */
    static boolean fuzzyTokenHit(String token, java.util.Set<String> programTokens, String searchable) {
        if (token == null || programTokens == null) {
            return false;
        }
        if (programTokens.contains(token)) {
            return true;
        }
        if (isCjk(token) && searchable != null
                && normalizeStampText(searchable).replace(" ", "").contains(token)) {
            return true;
        }
        for (String candidate : programTokens) {
            if (candidate.startsWith(token) || token.startsWith(candidate)) {
                if (Math.min(candidate.length(), token.length()) >= 4) {
                    return true;
                }
            }
            int limit = token.length() >= 8 ? 2 : token.length() >= 5 ? 1 : 0;
            if (limit > 0 && Math.abs(candidate.length() - token.length()) <= limit
                    && editDistance(token, candidate) <= limit) {
                return true;
            }
        }
        return false;
    }

    static int editDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = cur;
            cur = swap;
        }
        return prev[b.length()];
    }

    private static String normalizeStampText(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase().replaceAll("[^a-z0-9\\u4e00-\\u9fff]+", " ").trim()
                .replaceAll(" +", " ");
    }

    private static java.util.Set<String> stampTokens(String text) {
        java.util.Set<String> stop = new java.util.HashSet<String>(java.util.Arrays.asList(
                "stamp", "card", "kad", "setem", "cop", "loyalty", "reward", "rewards", "my",
                "promo", "promosi", "promotion", "offer", "tawaran", "voucher", "baucar",
                "coupon", "kupon", "discount", "diskaun", "points", "point", "mata", "ganjaran",
                "join", "daftar", "sertai", "register", "signup", "buy", "beli", "free",
                "percuma", "get", "the", "a", "an", "i", "want", "please", "pls", "for",
                "to", "of", "and", "facial", "treatment", "clinic", "session", "saya", "nak",
                "mahu", "ada", "got", "ah", "lah", "ya", "ke", "tak", "boleh", "still",
                "valid", "each", "only", "customer", "same", "book", "weekday"));
        java.util.Set<String> tokens = new java.util.HashSet<String>();
        String[] parts = normalizeStampText(text).split(" ");
        for (int i = 0; i < parts.length; i++) {
            String token = parts[i].trim();
            if (token.length() >= 2 && !stop.contains(token) && !token.matches("[0-9]+")) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static String stampLocale(String locale) {
        String code = locale == null ? "" : locale.toLowerCase();
        if (code.startsWith("ms") || code.startsWith("my") || code.startsWith("bm")) {
            return "ms";
        }
        if (code.startsWith("zh") || code.startsWith("yue")) {
            return "zh";
        }
        return "en";
    }

    private static String stampPick(String locale, String en, String ms, String zh) {
        String code = stampLocale(locale);
        return "ms".equals(code) ? ms : "zh".equals(code) ? zh : en;
    }

    public List<Map<String, Object>> history(Tenant tenant, Lead lead) {
        lead = effectiveLead(tenant, lead);
        if (tenant == null || lead == null || lead.getWaUser() == null) {
            return new ArrayList<Map<String, Object>>();
        }
        List<LoyaltyPrograms.Program> programs = savedPrograms(tenant);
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

    /** True when the customer is asking to redeem/claim their stamp card (EN/BM/中文). */
    public static boolean wantsRedeem(String text) {
        if (text == null) {
            return false;
        }
        String value = text.toLowerCase();
        if (value.contains("redeem") || value.contains("tebus")
                || value.contains("兑换") || value.contains("换奖")) {
            return true;
        }
        boolean action = value.contains("claim") || value.contains("tuntut")
                || value.contains("领取") || value.contains("use my") || value.contains("guna")
                || value.contains("用我") || value.contains("用印章");
        boolean subject = value.contains("stamp") || value.contains("setem") || value.contains("印章")
                || value.contains("reward") || value.contains("ganjaran") || value.contains("奖")
                || value.contains("card") || value.contains("kad") || value.contains("卡");
        return action && subject;
    }

    static boolean isRedeemedStatus(String status) {
        return "redeemed".equals(status) || "claimed".equals(status);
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
            return card + " " + reward + " is ready. Say redeem when you want it.";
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
        if (card != null && "removed".equals(card.getStatus())) {
            return "removed";
        }
        if (card != null && isRedeemedStatus(card.getStatus())) {
            return "redeemed";
        }
        if (card != null && "expired".equals(card.getStatus())) {
            return "expired";
        }
        if (program != null && program.month != null && !program.month.trim().isEmpty()
                && program.month.trim().compareTo(month) < 0) {
            return "expired";
        }
        Promotion promo = promotionFor(tenant, program);
        if (program != null && program.promotionId != null && !program.promotionId.trim().isEmpty()) {
            LocalDate today = LocalDate.now(LoyaltyPrograms.ZONE);
            if (promo != null && promo.getEndsOn() != null && promo.getEndsOn().isBefore(today)) {
                return "expired";
            }
            if (promo == null || !promo.isActive()
                    || !PromotionCategory.STAMP.equals(promo.getCategory())
                    || (promo.getStartsOn() != null && promo.getStartsOn().isAfter(today))) {
                return "inactive";
            }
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
        LoyaltyCard active = activeCardRow(tenant, lead, program, month);
        if (active != null) {
            return active;
        }
        LoyaltyCard exact = loyaltyCardRepository
                .findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                        tenant.getId(), lead.getWaUser(), program.id, cardMonth(program, month))
                .orElse(null);
        if (exact != null && !"removed".equals(exact.getStatus())) {
            return exact;
        }
        // Expired/inactive cards from an earlier month must still resolve so a
        // wallet link shows the plain expired/not-active state for that exact
        // card instead of silently enrolling or mismatching a different card.
        LoyaltyCard latest = null;
        for (LoyaltyCard row : loyaltyCardRepository
                .findByTenantIdAndWaUserOrderByIdAsc(tenant.getId(), lead.getWaUser())) {
            if (program.id.equals(baseProgramId(row.getProgramId()))
                    && !"removed".equals(row.getStatus())) {
                latest = row;
            }
        }
        return latest;
    }

    /**
     * The customer's one active card for this program, any month, including rows
     * created under a duplicate program entry for the same promotion. Null when none.
     */
    private LoyaltyCard activeCardRow(Tenant tenant, Lead lead, LoyaltyPrograms.Program program, String month) {
        if (tenant == null || tenant.getId() == null || lead == null || lead.getWaUser() == null || program == null) {
            return null;
        }
        java.util.Set<String> programIds = new java.util.HashSet<String>();
        programIds.add(program.id);
        List<LoyaltyPrograms.Program> programs = savedPrograms(tenant);
        for (int i = 0; i < programs.size(); i++) {
            if (LoyaltyPrograms.key(programs.get(i)).equals(LoyaltyPrograms.key(program))) {
                programIds.add(programs.get(i).id);
            }
        }
        List<LoyaltyCard> stored = loyaltyCardRepository
                .findByTenantIdAndWaUserOrderByIdAsc(tenant.getId(), lead.getWaUser());
        LoyaltyCard best = null;
        for (int i = 0; i < stored.size(); i++) {
            LoyaltyCard row = stored.get(i);
            if (!programIds.contains(baseProgramId(row.getProgramId()))
                    || !"active".equals(cardStatus(tenant, program, row, month))) {
                continue;
            }
            if (best == null
                    || String.valueOf(row.getYearMonth()).compareTo(String.valueOf(best.getYearMonth())) > 0) {
                best = row;
            }
        }
        return best;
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
            if (baseProgramId(programId).equals(program.id)) {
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
        return applyPromotionGoals(tenant,
                LoyaltyPrograms.read(tenant == null ? null : tenant.getLoyaltyPrograms(), tenant));
    }

    private List<LoyaltyPrograms.Program> savedPrograms(Tenant tenant) {
        return applyPromotionGoals(tenant,
                LoyaltyPrograms.saved(tenant == null ? null : tenant.getLoyaltyPrograms()));
    }

    /** The promotion configures how many stamps fill its card; a client-supplied goal is ignored. */
    private List<LoyaltyPrograms.Program> applyPromotionGoals(Tenant tenant,
                                                               List<LoyaltyPrograms.Program> programs) {
        if (tenant == null || tenant.getId() == null || programs == null) {
            return programs;
        }
        for (int i = 0; i < programs.size(); i++) {
            LoyaltyPrograms.Program program = programs.get(i);
            if (program == null || program.promotionId == null || program.promotionId.trim().isEmpty()) {
                continue;
            }
            Long id;
            try {
                id = Long.valueOf(program.promotionId.trim());
            } catch (NumberFormatException ex) {
                continue;
            }
            Promotion promo = promotionRepository.findByIdAndTenantId(id, tenant.getId()).orElse(null);
            if (promo == null) {
                continue;
            }
            // Promo is the single source: name, goal and reward always win over stored copies.
            if (promo.getTitle() != null && !promo.getTitle().trim().isEmpty()) {
                program.name = promo.getTitle().trim();
                program.event = promo.getTitle().trim();
            }
            if (promo.getStampGoal() != null
                    && promo.getStampGoal().intValue() >= 2 && promo.getStampGoal().intValue() <= 24) {
                program.goal = promo.getStampGoal().intValue();
            }
            if (promo.getStampReward() != null && !promo.getStampReward().trim().isEmpty()) {
                program.reward = promo.getStampReward().trim();
            }
        }
        return programs;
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
        LoyaltyCard card = storedCard(tenant, lead, program, month);
        return card == null ? 0 : Math.max(0, card.getStamps());
    }

    /** Base program id of a card row; re-added cycles carry a "~cycle" suffix. */
    static String baseProgramId(String programId) {
        if (programId == null) {
            return "";
        }
        int cut = programId.indexOf('~');
        return cut < 0 ? programId : programId.substring(0, cut);
    }

    /**
     * A brand-new active card for this program. When the same program+month row
     * already exists as redeemed/expired, the unique key
     * (tenant, customer, program, month) forbids a second plain row, so the new
     * cycle gets a suffixed program id and the old row stays untouched in history.
     */
    private LoyaltyCard newActiveCardRow(Tenant tenant, Lead lead, LoyaltyPrograms.Program program, String month) {
        String yearMonth = cardMonth(program, month);
        LoyaltyCard exact = loyaltyCardRepository
                .findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                        tenant.getId(), lead.getWaUser(), program.id, yearMonth)
                .orElse(null);
        LoyaltyCard card = new LoyaltyCard();
        card.setTenantId(tenant.getId());
        card.setWaUser(lead.getWaUser());
        card.setYearMonth(yearMonth);
        card.setStamps(0);
        card.setStatus("active");
        if (exact == null) {
            card.setProgramId(program.id);
            return card;
        }
        String suffix = "~" + Long.toString(System.currentTimeMillis(), 36);
        String base = program.id;
        if (base.length() + suffix.length() > 32) {
            base = base.substring(0, 32 - suffix.length());
        }
        card.setProgramId(base + suffix);
        return card;
    }

    /** When an expired card expired: promotion end date, else end of its month (Asia/Kuala_Lumpur). */
    private Instant expiredAt(Tenant tenant, LoyaltyPrograms.Program program, String yearMonth) {
        if (tenant != null && program != null && program.promotionId != null
                && !program.promotionId.trim().isEmpty()) {
            try {
                Promotion promo = promotionRepository
                        .findByIdAndTenantId(Long.valueOf(program.promotionId.trim()), tenant.getId())
                        .orElse(null);
                if (promo != null && promo.getEndsOn() != null) {
                    return promo.getEndsOn().atTime(23, 59).atZone(LoyaltyPrograms.ZONE).toInstant();
                }
            } catch (NumberFormatException ignored) {
                // fall through to month end
            }
        }
        String value = program != null && program.month != null && !program.month.trim().isEmpty()
                ? program.month.trim() : yearMonth;
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return java.time.YearMonth.parse(value.trim()).atEndOfMonth()
                    .atTime(23, 59).atZone(LoyaltyPrograms.ZONE).toInstant();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private LoyaltyCard cardRow(Tenant tenant, Lead lead, LoyaltyPrograms.Program program, String month) {
        String yearMonth = cardMonth(program, month);
        LoyaltyCard card = activeCardRow(tenant, lead, program, month);
        if (card != null) {
            return card;
        }
        card = loyaltyCardRepository
                .findByTenantIdAndWaUserAndProgramIdAndYearMonth(
                        tenant.getId(), lead.getWaUser(), program.id, yearMonth)
                .orElse(null);
        if (card != null && "removed".equals(card.getStatus())) {
            return newActiveCardRow(tenant, lead, program, month);
        }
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
        Map<String, Object> out = card(tenant, lead, programId);
        message = message + walletLine(tenant, lead, programId,
                out.get("cardId") instanceof Number
                        ? Long.valueOf(((Number) out.get("cardId")).longValue()) : null,
                tenant == null ? "en" : tenant.getLocale());
        String notifyError = notify ? notifyCustomer(tenant, lead.getWaUser(), message) : "";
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

    /** Merged customer: stamp card lives on the primary (lowest-id) lead,
     *  whichever channel the customer writes from. One person, one card. */
    Lead effectiveLead(Tenant tenant, Lead lead) {
        if (tenant == null || lead == null || lead.getCustomerId() == null) return lead;
        Lead best = lead;
        for (Lead sibling : leadRepository.findByTenantIdAndCustomerId(tenant.getId(), lead.getCustomerId())) {
            if (sibling.getId() != null && (best.getId() == null || sibling.getId().longValue() < best.getId().longValue())) {
                best = sibling;
            }
        }
        return best;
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
            conversationService.staffReply(tenant, waUser, message, false);
            return "";
        } catch (RuntimeException ex) {
            return ex.getMessage() == null ? "Could not send the stamp message." : ex.getMessage();
        }
    }
}
