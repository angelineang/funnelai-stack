package com.clinicbot.service;

import com.clinicbot.domain.Tenant;

/**
 * How the receptionist speaks for one company. The industry comes from the
 * company record, so a clinic and a restaurant do not share clinic wording.
 */
public interface CompanyVoiceService {

    String role(Tenant tenant);

    /** No trade is named here. The company record supplies the industry. */
    String industryGuard();

    String tone(String emotion);
}
