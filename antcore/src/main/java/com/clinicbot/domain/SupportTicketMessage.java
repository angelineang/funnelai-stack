package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
@Entity @Table(name="support_ticket_message", indexes={@Index(name="idx_support_msg_ticket",columnList="ticket_id,created_at")})
@Getter @Setter
public class SupportTicketMessage {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="ticket_id",nullable=false) private Long ticketId;
    @Column(length=160) private String author;
    /** customer | support */
    @Column(nullable=false,length=16) private String authorRole="customer";
    @Column(columnDefinition="text",nullable=false) private String body;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
}
