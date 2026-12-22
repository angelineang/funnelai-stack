package com.clinicbot.config;
import lombok.Getter; import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Component;
/** Optional platform-level fallbacks. Tenant-saved config always wins; missing env = graceful "not configured", never a fake connected state. */
@Component @Getter
public class IntegrationProperties {
    @Value("${GOOGLE_SHEETS_SERVICE_ACCOUNT_JSON:}") private String googleSheetsServiceAccountJson;
    @Value("${GOOGLE_SHEETS_SPREADSHEET_ID:}") private String googleSheetsSpreadsheetId;
    @Value("${GOOGLE_CLIENT_ID:}") private String googleClientId;
}
