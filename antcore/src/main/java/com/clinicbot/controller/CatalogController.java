package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.CatalogService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * P1d catalog: business type, service menu, products, carts/orders.
 * One home in the portal (Catalog page); Setup writes the same
 * business_type column. Type, products and order confirmation are
 * owner/admin only — staff can view and cancel an unconfirmed order.
 */
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private final CatalogService catalog;
    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;

    public CatalogController(CatalogService catalog,
                             PortalAuthService portalAuthService,
                             PortalAccessService portalAccessService) {
        this.catalog = catalog;
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> view(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return catalog.view(tenant, canManage(authorization));
    }

    @PostMapping("/{tenantCode}/business-type")
    public ResponseEntity<Map<String, Object>> businessType(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        requireOwner(authorization, "Only the company owner or admin can change the business type.");
        try {
            return ResponseEntity.ok(catalog.setBusinessType(tenant, actorLabel(authorization), body));
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/products")
    public ResponseEntity<Map<String, Object>> createProduct(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        requireOwner(authorization, "Only the company owner or admin can change products.");
        try {
            return ResponseEntity.ok(catalog.saveProduct(tenant, null, body));
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/products/{id}")
    public ResponseEntity<Map<String, Object>> updateProduct(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        requireOwner(authorization, "Only the company owner or admin can change products.");
        try {
            return ResponseEntity.ok(catalog.saveProduct(tenant, id, body));
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        }
    }

    /** Owner confirm creates the Stripe payment link. Staff cannot. */
    @PostMapping("/{tenantCode}/carts/{id}/confirm")
    public ResponseEntity<Map<String, Object>> confirmCart(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        requireOwner(authorization, "Only the company owner or admin can confirm an order and create its payment link.");
        try {
            return ResponseEntity.ok(catalog.confirmCart(tenant, actorLabel(authorization), id, body));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return error(ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/carts/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancelCart(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(catalog.cancelCart(tenant, id));
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        }
    }

    private void requireOwner(String authorization, String message) {
        if (!canManage(authorization)) {
            throw new PortalForbiddenException(message);
        }
    }

    private boolean canManage(String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        return actor != null && portalAccessService.canManageUsers(actor);
    }

    private String actorLabel(String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        if (actor == null) {
            return "owner";
        }
        if (actor.getEmail() != null && !actor.getEmail().trim().isEmpty()) {
            return actor.getEmail().trim();
        }
        if (actor.getUsername() != null && !actor.getUsername().trim().isEmpty()) {
            return actor.getUsername().trim();
        }
        return actor.getId() == null ? "owner" : "user:" + actor.getId();
    }

    private ResponseEntity<Map<String, Object>> error(String message) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("message", message);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(out);
    }
}
