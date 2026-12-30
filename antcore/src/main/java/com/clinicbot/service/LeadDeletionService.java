package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PlatformAuditLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PlatformAuditLogRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Permanent, tenant-scoped deletion of one channel lead (owner/admin only,
 * enforced by the controller). Removes the lead row plus its conversations,
 * captured data (on the lead row), bookings, payments, funnel events,
 * campaign/promo sends, comment-DM runs, pending actions, social comments
 * and phone calls keyed to that lead.
 *
 * Stamp/loyalty, wallet passes and bot memory belong to the merged customer
 * identity: when other channel leads for the same person remain, those rows
 * are re-keyed to the remaining primary lead instead of being wiped; when
 * this was the person's only lead they are deleted with the identity.
 * Merge dismissals for the lead are deleted and merge-audit references to
 * the lead are scrubbed. One platform audit row records who deleted which
 * lead id (no name/phone/IC values are stored in the audit detail).
 */
@Service
public class LeadDeletionService {

    private final LeadRepository leadRepository;
    private final PlatformAuditLogRepository auditRepository;
    private final JdbcTemplate jdbc;

    public LeadDeletionService(LeadRepository leadRepository,
                               PlatformAuditLogRepository auditRepository,
                               JdbcTemplate jdbc) {
        this.leadRepository = leadRepository;
        this.auditRepository = auditRepository;
        this.jdbc = jdbc;
    }

    @Transactional
    public Map<String, Object> deleteLead(Tenant tenant, Long leadId, String actor) {
        if (tenant == null || leadId == null) {
            throw new IllegalArgumentException("Customer not found in this company.");
        }
        Lead lead = leadRepository.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("Customer not found in this company.");
        }
        Long tenantId = tenant.getId();
        String waUser = lead.getWaUser();
        Long customerId = lead.getCustomerId();

        List<Lead> siblings = new ArrayList<Lead>();
        if (customerId != null) {
            for (Lead other : leadRepository.findByTenantIdAndCustomerId(tenantId, customerId)) {
                if (!leadId.equals(other.getId())) siblings.add(other);
            }
        }
        Lead remainingPrimary = siblings.isEmpty() ? null : siblings.get(0);
        for (Lead sibling : siblings) {
            if (sibling.getId() != null && remainingPrimary.getId() != null
                    && sibling.getId() < remainingPrimary.getId()) {
                remainingPrimary = sibling;
            }
        }

        Map<String, Integer> removed = new LinkedHashMap<String, Integer>();
        removed.put("messages", delete("delete from chat_log where tenant_id = ? and wa_user = ?",
                tenantId, waUser));
        removed.put("bookings", delete(
                "delete from booking_request where tenant_id = ? and (lead_id = ? or wa_user = ?)",
                tenantId, leadId, waUser));
        removed.put("payments", delete(
                "delete from customer_payment where tenant_id = ? and (lead_id = ? or wa_user = ?)",
                tenantId, leadId, waUser));
        removed.put("funnelEvents", delete(
                "delete from funnel_event where tenant_id = ? and wa_user = ?", tenantId, waUser));
        removed.put("pendingActions", delete(
                "delete from pending_action where tenant_id = ? and wa_user = ?", tenantId, waUser));
        removed.put("promoSends", delete(
                "delete from promo_send where tenant_id = ? and lead_id = ?", tenantId, leadId));
        removed.put("campaignRecipients", delete(
                "delete from wa_campaign_recipient where tenant_id = ? and (lead_id = ? or wa_user = ?)",
                tenantId, leadId, waUser));
        removed.put("commentDmRuns", delete(
                "delete from comment_dm_run where tenant_id = ? and (lead_id = ? or author_id = ?)",
                tenantId, leadId, waUser));
        removed.put("socialComments", delete(
                "delete from social_comment where tenant_id = ? and author_id = ?", tenantId, waUser));
        removed.put("phoneCalls", delete(
                "delete from phone_call where tenant_id = ? and caller = ?", tenantId, waUser));
        removed.put("mergeDismissals", delete(
                "delete from customer_merge_dismissal where tenant_id = ? and (lead_a_id = ? or lead_b_id = ?)",
                tenantId, leadId, leadId));
        scrubMergeAudits(tenantId, leadId, waUser);

        if (remainingPrimary == null) {
            // Only lead for this person: stamp, wallet and memory go too.
            removed.put("loyaltyCards", delete(
                    "delete from loyalty_card where tenant_id = ? and (wa_user = ?"
                            + (customerId == null ? ")" : " or customer_id = ?)"),
                    customerId == null ? new Object[]{tenantId, waUser}
                            : new Object[]{tenantId, waUser, customerId}));
            removed.put("loyaltyStamps", delete(
                    "delete from loyalty_stamp where tenant_id = ? and (wa_user = ?"
                            + (customerId == null ? ")" : " or customer_id = ?)"),
                    customerId == null ? new Object[]{tenantId, waUser}
                            : new Object[]{tenantId, waUser, customerId}));
            removed.put("walletPasses", delete(
                    "delete from wallet_pass_registration where tenant_id = ? and wa_user = ?",
                    tenantId, waUser));
            removed.put("walletRedeemCodes", delete(
                    "delete from wallet_redeem_code where tenant_id = ? and wa_user = ?",
                    tenantId, waUser));
            removed.put("memory", delete(
                    "delete from customer_memory where tenant_id = ? and (wa_user = ?"
                            + (customerId == null ? ")" : " or customer_id = ?)"),
                    customerId == null ? new Object[]{tenantId, waUser}
                            : new Object[]{tenantId, waUser, customerId}));
            if (customerId != null) {
                removed.put("customerIdentity", delete(
                        "delete from customer_identity where tenant_id = ? and id = ?",
                        tenantId, customerId));
            }
        } else {
            // Same person still reachable on another channel: shared stamp
            // card / wallet / memory move to the remaining primary lead key.
            String nextKey = remainingPrimary.getWaUser();
            if (nextKey != null && !nextKey.equals(waUser)) {
                rekeyCards(tenantId, waUser, nextKey);
                rekey("loyalty_stamp", tenantId, waUser, nextKey);
                rekey("wallet_pass_registration", tenantId, waUser, nextKey);
                rekey("wallet_redeem_code", tenantId, waUser, nextKey);
                rekeyMemory(tenantId, waUser, nextKey, customerId);
            }
            jdbc.update("update customer_identity set primary_lead_id = ?"
                            + " where tenant_id = ? and id = ?",
                    remainingPrimary.getId(), tenantId, customerId);
        }

        removed.put("lead", delete("delete from lead where tenant_id = ? and id = ?",
                tenantId, leadId));

        PlatformAuditLog audit = new PlatformAuditLog();
        audit.setTenantId(tenantId);
        audit.setTenantCode(tenant.getCode());
        audit.setActor(actor == null || actor.trim().isEmpty() ? "owner/admin" : actor.trim());
        audit.setAction("lead.deleted");
        audit.setTarget("lead:" + leadId);
        audit.setDetail("channel=" + channelOf(lead) + " removed=" + removed
                + " remainingChannelLeads=" + siblings.size());
        auditRepository.save(audit);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("deletedLeadId", leadId);
        out.put("removed", removed);
        out.put("remainingChannelLeads", Integer.valueOf(siblings.size()));
        return out;
    }

    private int delete(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    private void rekey(String table, Long tenantId, String fromKey, String toKey) {
        jdbc.update("update " + table + " set wa_user = ? where tenant_id = ? and wa_user = ?",
                toKey, tenantId, fromKey);
    }

    /** loyalty_card is unique per (tenant, wa_user, program, month) and a
     *  merged customer's source card sits at the destination key marked
     *  merged, so re-key row by row resolving collisions. */
    private void rekeyCards(Long tenantId, String fromKey, String toKey) {
        List<Map<String, Object>> cards = jdbc.queryForList(
                "select id, program_id, year_month, stamps, status from loyalty_card"
                        + " where tenant_id = ? and wa_user = ?", tenantId, fromKey);
        for (Map<String, Object> card : cards) {
            List<Map<String, Object>> dest = jdbc.queryForList(
                    "select id, stamps, status from loyalty_card where tenant_id = ?"
                            + " and wa_user = ? and program_id = ? and year_month = ?",
                    tenantId, toKey, card.get("program_id"), card.get("year_month"));
            if (dest.isEmpty()) {
                jdbc.update("update loyalty_card set wa_user = ? where id = ?",
                        toKey, card.get("id"));
                continue;
            }
            Map<String, Object> existing = dest.get(0);
            boolean cardActive = isActiveCard(text(card.get("status")));
            boolean destActive = isActiveCard(text(existing.get("status")));
            if (cardActive && destActive) {
                int total = number(existing.get("stamps")) + number(card.get("stamps"));
                jdbc.update("update loyalty_card set stamps = ? where id = ?",
                        Integer.valueOf(total), existing.get("id"));
                jdbc.update("delete from loyalty_card where id = ?", card.get("id"));
            } else if (cardActive) {
                // Destination is merged/redeemed/expired history (stamp events
                // keep the record); the live card takes the key.
                jdbc.update("delete from loyalty_card where id = ?", existing.get("id"));
                jdbc.update("update loyalty_card set wa_user = ? where id = ?",
                        toKey, card.get("id"));
            } else {
                jdbc.update("delete from loyalty_card where id = ?", card.get("id"));
            }
        }
    }

    private static boolean isActiveCard(String status) {
        return status == null || status.trim().isEmpty() || "active".equals(status.trim());
    }

    private static int number(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private void rekeyMemory(Long tenantId, String fromKey, String toKey, Long customerId) {
        // customer_memory is unique per (tenant, wa_user): if the remaining
        // lead already has a memory row, the shared one is the customer_id
        // row; drop the duplicate keyed to the deleted lead instead.
        Integer existing = jdbc.queryForObject(
                "select count(*) from customer_memory where tenant_id = ? and wa_user = ?",
                Integer.class, tenantId, toKey);
        if (existing != null && existing.intValue() > 0) {
            jdbc.update("delete from customer_memory where tenant_id = ? and wa_user = ?"
                            + (customerId == null ? "" : " and (customer_id is null or customer_id <> ?)"),
                    customerId == null ? new Object[]{tenantId, fromKey}
                            : new Object[]{tenantId, fromKey, customerId});
            if (customerId != null) {
                jdbc.update("update customer_memory set wa_user = ?"
                                + " where tenant_id = ? and customer_id = ? and wa_user = ?",
                        toKey, tenantId, customerId, fromKey);
            }
        } else {
            rekey("customer_memory", tenantId, fromKey, toKey);
        }
    }

    /** Remove this lead from merge-audit snapshots; drop audits left empty. */
    private void scrubMergeAudits(Long tenantId, Long leadId, String waUser) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, moved_lead_ids, stamp_snapshot, lead_stamp_snapshot"
                        + " from customer_merge_audit where tenant_id = ?", tenantId);
        for (Map<String, Object> row : rows) {
            String moved = scrubIdList(text(row.get("moved_lead_ids")), leadId);
            String stamps = scrubLines(text(row.get("stamp_snapshot")), waUser, 1);
            String leadStamps = scrubLines(text(row.get("lead_stamp_snapshot")),
                    String.valueOf(leadId), 0);
            boolean changed = !eq(moved, text(row.get("moved_lead_ids")))
                    || !eq(stamps, text(row.get("stamp_snapshot")))
                    || !eq(leadStamps, text(row.get("lead_stamp_snapshot")));
            if (!changed) continue;
            if (moved == null || moved.trim().isEmpty()) {
                jdbc.update("delete from customer_merge_audit where tenant_id = ? and id = ?",
                        tenantId, row.get("id"));
            } else {
                jdbc.update("update customer_merge_audit set moved_lead_ids = ?,"
                                + " stamp_snapshot = ?, lead_stamp_snapshot = ?"
                                + " where tenant_id = ? and id = ?",
                        moved, stamps, leadStamps, tenantId, row.get("id"));
            }
        }
    }

    static String scrubIdList(String csv, Long leadId) {
        if (csv == null) return null;
        List<String> kept = new ArrayList<String>();
        for (String part : csv.split(",")) {
            String value = part.trim();
            if (value.isEmpty() || value.equals(String.valueOf(leadId))) continue;
            kept.add(value);
        }
        return kept.isEmpty() ? "" : join(kept, ",");
    }

    /** Drop snapshot lines whose field at {@code index} equals {@code value}. */
    static String scrubLines(String snapshot, String value, int index) {
        if (snapshot == null || value == null) return snapshot;
        List<String> kept = new ArrayList<String>();
        for (String line : snapshot.split("\n")) {
            String[] fields = line.split("\\|", -1);
            if (fields.length > index && value.equals(fields[index].trim())) continue;
            if (!line.trim().isEmpty()) kept.add(line);
        }
        return kept.isEmpty() ? "" : join(kept, "\n");
    }

    private static String join(List<String> parts, String separator) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(separator);
            out.append(part);
        }
        return out.toString();
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String channelOf(Lead lead) {
        String channel = lead.getChannel();
        return channel == null || channel.trim().isEmpty() ? "whatsapp" : channel.trim();
    }
}
