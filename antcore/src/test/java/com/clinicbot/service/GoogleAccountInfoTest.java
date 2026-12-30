package com.clinicbot.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleAccountInfoTest {

    @Test
    void parseEmailAndName() {
        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("email", " nuvoclinic.my@gmail.com ");
        profile.put("name", "Nuvo Clinic");
        String[] account = GoogleAccountInfo.parse(profile);
        assertEquals("nuvoclinic.my@gmail.com", account[0]);
        assertEquals("Nuvo Clinic", account[1]);
    }

    @Test
    void parseMissingOrBlankIsUnknownNeverFake() {
        assertNull(GoogleAccountInfo.parse(null)[0]);
        assertNull(GoogleAccountInfo.parse(new LinkedHashMap<String, Object>())[1]);
        Map<String, Object> blank = new LinkedHashMap<String, Object>();
        blank.put("email", "  ");
        assertNull(GoogleAccountInfo.parse(blank)[0]);
    }

    @Test
    void fetchFailureLeavesAccountUnknown() {
        RestTemplate rest = mock(RestTemplate.class);
        when(rest.exchange(anyString(), eq(HttpMethod.GET), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.UNAUTHORIZED));
        String[] account = GoogleAccountInfo.fetch(rest, "old-token-without-identity-scope");
        assertNull(account[0]);
        assertNull(account[1]);
    }

    @Test
    @SuppressWarnings("unchecked")
    void fetchReadsUserinfo() {
        RestTemplate rest = mock(RestTemplate.class);
        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("email", "nuvoclinic.my@gmail.com");
        profile.put("name", "Nuvo Clinic");
        when(rest.exchange(anyString(), eq(HttpMethod.GET), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(new ResponseEntity<Map>(profile, HttpStatus.OK));
        String[] account = GoogleAccountInfo.fetch(rest, "access-token");
        assertEquals("nuvoclinic.my@gmail.com", account[0]);
        assertEquals("Nuvo Clinic", account[1]);
    }
}
