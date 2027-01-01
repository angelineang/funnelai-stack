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

/**
 * One line in a {@link CustomerCart}. Name and price are snapshots taken
 * when the customer adds the product, so renaming or repricing the catalog
 * product never rewrites a cart the customer already saw.
 */
@Entity
@Table(name = "customer_cart_item", indexes = {
        @Index(name = "idx_cart_item_cart", columnList = "cart_id"),
        @Index(name = "idx_cart_item_tenant", columnList = "tenant_id")
})
@Getter
@Setter
public class CustomerCartItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "cart_id", nullable = false)
    private Long cartId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "name_snapshot", nullable = false, length = 160)
    private String nameSnapshot;

    @Column(name = "sku_snapshot", length = 64)
    private String skuSnapshot;

    @Column(name = "price_sen_snapshot", nullable = false)
    private long priceSenSnapshot;

    @Column(nullable = false)
    private int quantity = 1;

    public long lineTotalSen() {
        return priceSenSnapshot * (long) quantity;
    }
}
