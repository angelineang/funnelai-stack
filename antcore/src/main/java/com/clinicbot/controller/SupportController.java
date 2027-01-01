package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.StatusService;
import com.clinicbot.service.SupportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Support & SLA: tickets (tenant + superuser admin queue), SLA plans,
 * data export, audit viewer, backup status, incident management.
 * Export/audit/backup are superuser-only (Angeline, 2026-12-30): tenant
 * owner/admin/staff cannot export data or see backup ops info, at API level too.
 */
@RestController
@RequestMapping("/api/support")
public class SupportController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final SupportService support;
    private final StatusService status;

    public SupportController(PortalAuthService portalAuthService,
                             PortalAccessService portalAccessService,
                             SupportService support, StatusService status) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.support = support;
        this.status = status;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> home(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        boolean admin = isAdmin(auth);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("isAdmin", Boolean.valueOf(admin));
        out.put("canManage", Boolean.valueOf(canManage(auth)));
        out.put("plan", tenant.getColony());
        out.put("sla", support.slaPlans(tenant.getColony()));
        out.put("tickets", support.listTickets(tenant, admin, null));
        out.put("status", status.publicStatus());
        // Reliability proof: company owner/admin + superuser only, not staff.
        if (canManage(auth)) {
            out.put("reliability", support.reliability(tenant, admin));
        }
        // Superuser only: tenants get no export counts or backup ops info.
        if (admin) {
            out.put("export", support.exportCounts(tenant));
            out.put("backup", support.backupStatus(tenant));
        }
        return out;
    }

    @PostMapping("/{tenantCode}/tickets")
    public Map<String, Object> createTicket(@RequestHeader(value = "Authorization", required = false) String auth,
                                            @PathVariable String tenantCode,
                                            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return support.createTicket(tenant, actor(auth), body == null ? new LinkedHashMap<String, Object>() : body);
    }

    @GetMapping("/{tenantCode}/tickets")
    public Map<String, Object> tickets(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @PathVariable String tenantCode,
                                       @RequestParam(required = false) String statusFilter) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tickets", support.listTickets(tenant, isAdmin(auth), statusFilter));
        out.put("isAdmin", Boolean.valueOf(isAdmin(auth)));
        return out;
    }

    @GetMapping("/{tenantCode}/tickets/{id}")
    public Map<String, Object> ticket(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return support.ticketDetail(tenant, isAdmin(auth), id);
    }

    /** Cross-tenant admin queue. Superuser only — company owner/admin gets 403. */
    @GetMapping("/{tenantCode}/queue")
    public Map<String, Object> queue(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode,
                                     @RequestParam(required = false) String filter) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return support.adminQueue(tenant, isAdmin(auth), filter);
    }

    /** Attachment download: own company or superuser, enforced in the service. */
    @GetMapping("/{tenantCode}/tickets/{id}/attachments/{attachmentId}")
    public ResponseEntity<byte[]> attachment(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @PathVariable String tenantCode, @PathVariable Long id,
                                             @PathVariable Long attachmentId) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        SupportService.AttachmentDownload file = support.attachmentDownload(tenant, isAdmin(auth), id, attachmentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName + "\"")
                .header(HttpHeaders.CONTENT_TYPE, file.mimeType)
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes);
    }

    @PostMapping("/{tenantCode}/tickets/{id}/reply")
    public Map<String, Object> reply(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode, @PathVariable Long id,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return support.reply(tenant, isAdmin(auth), actor(auth), id,
                body == null ? new LinkedHashMap<String, Object>() : body);
    }

    @PutMapping("/{tenantCode}/tickets/{id}")
    public Map<String, Object> updateTicket(@RequestHeader(value = "Authorization", required = false) String auth,
                                            @PathVariable String tenantCode, @PathVariable Long id,
                                            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return support.updateTicket(tenant, isAdmin(auth), actor(auth), id,
                body == null ? new LinkedHashMap<String, Object>() : body);
    }

    @GetMapping("/{tenantCode}/audit")
    public Map<String, Object> audit(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(required = false) Integer limit) {
        // Audit log is superuser-only; company users do not see the tab or API.
        Tenant tenant = requireAdmin(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rows", support.auditLog(tenant, q, limit == null ? 200 : limit.intValue()));
        return out;
    }

    @GetMapping("/{tenantCode}/export")
    public ResponseEntity<byte[]> export(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode,
                                         @RequestParam(defaultValue = "all") String dataset,
                                         @RequestParam(defaultValue = "json") String format) {
        Tenant tenant = requireAdmin(auth, tenantCode);
        String cleanDataset = dataset == null ? "all" : dataset.trim().toLowerCase();
        String cleanFormat = format == null ? "json" : format.trim().toLowerCase();
        String filename = "antcore-" + tenant.getCode() + "-" + cleanDataset + "-" + LocalDate.now();
        if ("csv".equals(cleanFormat)) {
            if ("all".equals(cleanDataset)) {
                throw new IllegalArgumentException("CSV export is per dataset; use format=json for all.");
            }
            String csv = support.exportCsv(tenant, actor(auth), cleanDataset);
            return download(csv, filename + ".csv", "text/csv;charset=UTF-8");
        }
        String json = support.exportJson(tenant, actor(auth), cleanDataset);
        return download(json, filename + ".json", MediaType.APPLICATION_JSON_VALUE);
    }

    @GetMapping("/{tenantCode}/backup")
    public Map<String, Object> backup(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode) {
        Tenant tenant = requireAdmin(auth, tenantCode);
        return support.backupStatus(tenant);
    }

    @PostMapping("/{tenantCode}/incidents")
    public Map<String, Object> createIncident(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode,
                                              @RequestBody Map<String, Object> body) {
        Tenant tenant = requireAdmin(auth, tenantCode);
        Map<String, Object> incident = status.createIncident(actor(auth),
                body == null ? new LinkedHashMap<String, Object>() : body);
        support.audit(tenant, actor(auth), "STATUS_INCIDENT_CREATE",
                "incident:" + incident.get("id"), String.valueOf(incident.get("title")));
        return incident;
    }

    @PutMapping("/{tenantCode}/incidents/{id}")
    public Map<String, Object> updateIncident(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode, @PathVariable Long id,
                                              @RequestBody Map<String, Object> body) {
        Tenant tenant = requireAdmin(auth, tenantCode);
        Map<String, Object> incident = status.updateIncident(id,
                body == null ? new LinkedHashMap<String, Object>() : body);
        support.audit(tenant, actor(auth), "STATUS_INCIDENT_UPDATE",
                "incident:" + id, "status=" + incident.get("status"));
        return incident;
    }

    private ResponseEntity<byte[]> download(String content, String filename, String contentType) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .body(content.getBytes(StandardCharsets.UTF_8));
    }


    private Tenant requireAdmin(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (!isAdmin(auth)) {
            throw new PortalForbiddenException("Only the Antcore support team can do this.");
        }
        return tenant;
    }

    private boolean isAdmin(String auth) {
        PortalUser user = portalAuthService.findSessionUser(auth);
        return user != null && portalAccessService.isSuperuser(user);
    }

    private boolean canManage(String auth) {
        PortalUser user = portalAuthService.findSessionUser(auth);
        return user != null && (portalAccessService.isSuperuser(user) || portalAccessService.canManageUsers(user));
    }

    private String actor(String auth) {
        String label = portalAuthService.actorLabel(auth);
        return label == null || label.isEmpty() ? "portal user" : label;
    }
}
