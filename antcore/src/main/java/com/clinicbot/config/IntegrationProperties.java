package com.clinicbot.config;
import lombok.Getter; import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Component;
/** Optional platform-level fallbacks. Tenant-saved config always wins; missing env = graceful "not configured", never a fake connected state. Env conversion tokens are a fallback for the platform's own dataset/pixel only — each tenant should save its own encrypted token in Integrations. */
@Component @Getter
public class IntegrationProperties {
    @Value("${GOOGLE_SHEETS_SERVICE_ACCOUNT_JSON:}") private String googleSheetsServiceAccountJson;
    @Value("${GOOGLE_SHEETS_SPREADSHEET_ID:}") private String googleSheetsSpreadsheetId;
    @Value("${GOOGLE_CLIENT_ID:}") private String googleClientId;
    @Value("${META_CAPI_DATASET_ID:}") private String metaCapiDatasetId;
    @Value("${META_CAPI_ACCESS_TOKEN:}") private String metaCapiAccessToken;
    @Value("${TIKTOK_PIXEL_CODE:}") private String tiktokPixelCode;
    @Value("${TIKTOK_ACCESS_TOKEN:}") private String tiktokAccessToken;
}
