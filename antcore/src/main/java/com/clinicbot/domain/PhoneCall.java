package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.Instant;

/** Inbound call transcript and whether a slot was booked from it. */
@Entity
@Table(name = "phone_call")
@Getter
@Setter
public class PhoneCall {

    public static final String BOOKED = "BOOKED";
    public static final String NEEDS_TIME = "NEEDS_TIME";
    public static final String NO_SLOT = "NO_SLOT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "caller", length = 64)
    private String caller;

    @Type(type = "text")
    @Column(nullable = false)
    private String transcript;

    @Column(nullable = false, length = 16)
    private String outcome = NEEDS_TIME;

    @Column(name = "slot_start")
    private Instant slotStart;

    @Column(length = 255)
    private String reply;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
