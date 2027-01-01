package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import java.time.Instant;

/**
 * One sellable product for a RETAIL or HYBRID business (P1d catalog).
 * This row is the single source for the product price the bot quotes and
 * the cart charges; knowledge text is reference only and never priced from.
 * Stock is nullable: null means "not tracked", never silently zero.
 * All columns are nullable/defaulted so old databases migrate with
 * ddl-auto=update and existing tenants are untouched.
 */
@Entity
@Table(name = "catalog_product", indexes = {
        @Index(name = "idx_cprod_tenant", columnList = "tenant_id"),
        @Index(name = "idx_cprod_tenant_sku", columnList = "tenant_id,sku")
})
@Getter
@Setter
public class CatalogProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(nullable = false, length = 160)
    private String name;

    /** Owner's stock-keeping unit. Null when the business does not use SKUs. */
    @Column(length = 64)
    private String sku;

    @Column(length = 500)
    private String description;

    /** Price in sen (MYR minor unit). The only price a cart may charge. */
    @Column(name = "price_sen", nullable = false)
    private long priceSen;

    /** Units on hand. Null = stock not tracked (owner confirms availability). */
    @Column(name = "stock_qty")
    private Integer stockQty;

    @Column(name = "delivery_available")
    private Boolean deliveryAvailable;

    @Column(name = "pickup_available")
    private Boolean pickupAvailable;

    @Column(nullable = false, columnDefinition = "boolean not null default true")
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public boolean isDeliveryAvailable() {
        return deliveryAvailable == null || deliveryAvailable.booleanValue();
    }

    public boolean isPickupAvailable() {
        return pickupAvailable == null || pickupAvailable.booleanValue();
    }

    /** True when tracked stock can cover qty. Untracked stock never blocks here. */
    public boolean canCover(int qty) {
        return stockQty == null || stockQty.intValue() >= qty;
    }
}
