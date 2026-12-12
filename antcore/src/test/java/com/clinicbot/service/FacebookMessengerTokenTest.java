package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RestTemplate;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FacebookMessengerTokenTest {

    @Test
    void savedPageTokenIsUsed() {
        CompanyChannel row = facebook();
        row.setAccountId("act_9");
        row.setAccessToken("user-token");
        row.setPageId("555");
        row.setPageAccessToken("page-token");
        assertEquals("555", FacebookMessengerService.pageId(row));
        assertEquals("page-token", FacebookMessengerService.sendToken(row));
    }

    @Test
    void adAccountTokenIsNotUsedAsAPageToken() {
        CompanyChannel row = facebook();
        row.setAccountId("act_9");
        row.setAccessToken("user-token");
        assertNull(FacebookMessengerService.pageId(row));
        assertNull(FacebookMessengerService.sendToken(row));
    }

    @Test
    void pageStoredAsTheAccountUsesThatSavedToken() {
        CompanyChannel row = facebook();
        row.setAccountId("555");
        row.setAccessToken("saved-token");
        assertEquals("555", FacebookMessengerService.pageId(row));
        assertEquals("saved-token", FacebookMessengerService.sendToken(row));
    }

    @Test
    void changemeIsNotAToken() {
        CompanyChannel row = facebook();
        row.setPageId("555");
        row.setPageAccessToken("changeme");
        row.setAccountId("act_9");
        row.setAccessToken("changeme");
        assertEquals("555", FacebookMessengerService.pageId(row));
        assertNull(FacebookMessengerService.sendToken(row));
    }

    @Test
    void twoCompaniesSharingAPageAreNotChosen() {
        CompanyChannelRepository repo = mock(CompanyChannelRepository.class);
        CompanyChannel first = facebook();
        first.setTenantId(Long.valueOf(1L));
        first.setPageId("555");
        CompanyChannel second = facebook();
        second.setTenantId(Long.valueOf(2L));
        second.setPageId("555");
        when(repo.findByPlatformAndPageId("facebook", "555")).thenReturn(Arrays.asList(first, second));
        FacebookMessengerService service = service(repo);
        assertNull(service.findConnectedPage("555"));
        verify(repo, never()).findByPlatformAndAccountId(anyString(), anyString());
    }

    @Test
    void staffSendWithoutAPageTokenDoesNotCallGraph() {
        CompanyChannelRepository repo = mock(CompanyChannelRepository.class);
        RestTemplate http = mock(RestTemplate.class);
        CompanyChannel row = facebook();
        row.setTenantId(Long.valueOf(4L));
        row.setAccountId("act_9");
        row.setAccessToken("user-token");
        when(repo.findByTenantIdAndPlatform(Long.valueOf(4L), "facebook")).thenReturn(java.util.Optional.of(row));
        FacebookMessengerService service = new FacebookMessengerService(http, new MetaProperties(), new AppProperties(), repo, mock(TelemetryService.class));
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(4L));
        assertThrows(IllegalStateException.class, () -> service.sendToCompany(tenant, "999", "Hello"));
        verify(http, never()).exchange(anyString(), any(HttpMethod.class), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void blankTokenDoesNotCallGraph() {
        RestTemplate http = mock(RestTemplate.class);
        FacebookMessengerService service = new FacebookMessengerService(
                http, new MetaProperties(), new AppProperties(), mock(CompanyChannelRepository.class), mock(TelemetryService.class));
        assertThrows(IllegalStateException.class, () -> service.sendText("555", "", "999", "Hello"));
        verify(http, never()).exchange(anyString(), any(HttpMethod.class), any(HttpEntity.class), eq(String.class));
    }

    @Test
    void anotherCompanysPageIsNotUsed() {
        CompanyChannelRepository repo = mock(CompanyChannelRepository.class);
        when(repo.findByTenantIdAndPlatform(Long.valueOf(4L), "facebook")).thenReturn(java.util.Optional.empty());
        when(repo.findByPlatformAndPageId("facebook", "555")).thenReturn(Collections.<CompanyChannel>emptyList());
        FacebookMessengerService service = service(repo);
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(4L));
        assertNull(service.channelFor(tenant));
        assertThrows(IllegalStateException.class, () -> service.sendToCompany(tenant, "999", "Hello"));
    }

    private static FacebookMessengerService service(CompanyChannelRepository repo) {
        return new FacebookMessengerService(mock(RestTemplate.class), new MetaProperties(), new AppProperties(), repo, mock(TelemetryService.class));
    }

    private static CompanyChannel facebook() {
        CompanyChannel row = new CompanyChannel();
        row.setPlatform("facebook");
        return row;
    }
}
