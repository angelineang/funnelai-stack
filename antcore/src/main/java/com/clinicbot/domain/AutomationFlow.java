package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One chat keyword flow (P1a visual flow builder): when an inbound customer
 * chat message (WhatsApp / Messenger / Instagram DM) matches the keyword on
 * the chosen channel, run the ordered steps (reply / ask booking / handover /
 * tag / create lead). Lives beside Comment-to-DM in the Automation tab; that
 * feature triggers on comments, this one on chat messages — one home, two
 * trigger kinds, no duplicate surface.
 *
 * Old-DB safe: brand-new table, every column nullable except the tenant scope,
 * so ddl-auto=update creates it without touching existing rows.
 */
@Entity
@Table(name = "automation_flow", indexes = {
        @Index(name = "idx_automation_flow_tenant", columnList = "tenant_id,enabled")
})
@Getter
@Setter
public class AutomationFlow {

    public static final String CHANNEL_ANY = "ANY";
    public static final String CHANNEL_WHATSAPP = "WHATSAPP";
    public static final String CHANNEL_FACEBOOK = "FACEBOOK";
    public static final String CHANNEL_INSTAGRAM = "INSTAGRAM";

    public static final String MATCH_CONTAINS = "CONTAINS";
    public static final String MATCH_EXACT = "EXACT";
    public static final String MATCH_STARTS_WITH = "STARTS_WITH";

    // Step types stored in stepsJson.
    public static final String STEP_REPLY = "REPLY";
    public static final String STEP_ASK_BOOKING = "ASK_BOOKING";
    public static final String STEP_HANDOVER = "HANDOVER";
    public static final String STEP_TAG = "TAG";
    public static final String STEP_CREATE_LEAD = "CREATE_LEAD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(length = 255)
    private String name;

    /** ANY, WHATSAPP, FACEBOOK or INSTAGRAM. */
    @Column(length = 16)
    private String channel = CHANNEL_ANY;

    @Column(length = 128)
    private String keyword;

    /** CONTAINS, EXACT or STARTS_WITH (case-insensitive). */
    @Column(name = "match_type", length = 16)
    private String matchType = MATCH_CONTAINS;

    /** Ordered steps as JSON: [{"type":"REPLY","text":"..."},{"type":"TAG","tag":"vip"}] */
    @Type(type = "text")
    @Column(name = "steps_json")
    private String stepsJson;

    @Column
    private Boolean enabled = Boolean.TRUE;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
