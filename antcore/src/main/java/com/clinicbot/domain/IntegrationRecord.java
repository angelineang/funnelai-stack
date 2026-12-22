package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** A record synced in from Shopify/WooCommerce/HubSpot, upserted by external id. */
@Entity @Table(name="integration_record", uniqueConstraints=@UniqueConstraint(name="uq_int_record",columnNames={"tenant_id","provider","kind","external_id"}),
  indexes={@Index(name="idx_int_record_tenant",columnList="tenant_id,provider,kind")})
@Getter @Setter
public class IntegrationRecord {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="tenant_id",nullable=false) private Long tenantId;
    @Column(nullable=false,length=32) private String provider;
    @Column(nullable=false,length=32) private String kind; // order, product, customer, contact, deal
    @Column(name="external_id",nullable=false,length=128) private String externalId;
    @Column(length=255) private String title;
    @Column(name="summary_json",columnDefinition="text") private String summaryJson;
    @Column(name="synced_at",nullable=false) private Instant syncedAt=Instant.now();
}
