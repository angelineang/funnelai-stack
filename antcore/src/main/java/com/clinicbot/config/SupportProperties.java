package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Support / status / backup configuration (app.support.*).
 * Backup truth comes from ops, not the app: set BACKUP_SCHEDULE and
 * BACKUP_LAST_SUCCESS_AT (ISO-8601) from the ECS backup job when one runs.
 * Blank = the portal honestly says automated backup is not confirmed.
 */
@Component
@ConfigurationProperties(prefix = "app.support")
@Getter
@Setter
public class SupportProperties {
    private String backupSchedule = "";
    private String backupLastSuccessAt = "";
    private String backupLocation = "";
    private String supportEmail = "admin@antcore.ai";
}
