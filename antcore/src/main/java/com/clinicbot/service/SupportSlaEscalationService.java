package com.clinicbot.service;

import com.clinicbot.domain.SupportTicket;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.SupportTicketRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Periodic SLA breach check (same scheduler pattern as booking expiry).
 * A breached first-response or resolution clock escalates the ticket once
 * per breach level: priority bumps one step, escalated flag is set, and an
 * audit row is written. Idempotent — re-running never bumps twice for the
 * same level, and resolved/closed tickets never escalate.
 */
@Service
public class SupportSlaEscalationService {

    private static final Logger log = LoggerFactory.getLogger(SupportSlaEscalationService.class);
    static final List<String> OPEN_STATUSES = Arrays.asList(
            SupportTicket.OPEN, SupportTicket.IN_PROGRESS, SupportTicket.WAITING_CUSTOMER);

    private final SupportTicketRepository ticketRepository;
    private final TenantRepository tenantRepository;
    private final SupportService supportService;

    public SupportSlaEscalationService(SupportTicketRepository ticketRepository,
                                       TenantRepository tenantRepository,
                                       SupportService supportService) {
        this.ticketRepository = ticketRepository;
        this.tenantRepository = tenantRepository;
        this.supportService = supportService;
    }

    @Scheduled(cron = "15 */5 * * * *")
    public void escalateBreachedScheduled() {
        try {
            escalateBreached(Instant.now());
        } catch (Exception ex) {
            log.error("Support SLA escalation job failed", ex);
        }
    }

    /** Escalate every currently-breached open ticket. Returns how many changed. */
    @Transactional
    public int escalateBreached(Instant now) {
        Instant at = now == null ? Instant.now() : now;
        int changed = 0;
        for (SupportTicket ticket : ticketRepository.findByStatusInOrderByCreatedAtAsc(OPEN_STATUSES)) {
            if (!SupportService.applyEscalation(ticket, at)) continue;
            ticketRepository.save(ticket);
            changed++;
            Tenant tenant = tenantRepository.findById(ticket.getTenantId()).orElse(null);
            supportService.audit(tenant, "system", "SUPPORT_TICKET_ESCALATED",
                    "ticket:" + ticket.getId(),
                    "level=" + ticket.getEscalationLevel() + " priority=" + ticket.getPriority());
        }
        if (changed > 0) log.info("Escalated {} SLA-breached support ticket(s)", changed);
        return changed;
    }
}
