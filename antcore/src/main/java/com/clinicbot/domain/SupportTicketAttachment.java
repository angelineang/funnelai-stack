package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import org.hibernate.annotations.Type;
import javax.persistence.*; import java.time.Instant;
/**
 * One file attached to a support ticket message. Bytes are stored base64 in
 * a text column (same pattern as the tenant logo) so no object-store config
 * is needed; size/mime are validated server-side before anything is saved.
 * tenantId is denormalised so downloads can be tenant-scoped without a join.
 */
@Entity @Table(name="support_ticket_attachment", indexes={
        @Index(name="idx_support_att_ticket",columnList="ticket_id,created_at"),
        @Index(name="idx_support_att_tenant",columnList="tenant_id")})
@Getter @Setter
public class SupportTicketAttachment {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="ticket_id",nullable=false) private Long ticketId;
    @Column(name="message_id") private Long messageId;
    @Column(name="tenant_id",nullable=false) private Long tenantId;
    @Column(name="file_name",nullable=false,length=200) private String fileName;
    @Column(name="mime_type",nullable=false,length=100) private String mimeType;
    @Column(name="size_bytes",nullable=false) private long sizeBytes;
    @Type(type="text") @Column(name="data_base64",nullable=false) private String dataBase64;
    @Column(name="uploaded_by",length=160) private String uploadedBy;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
}
