package com.clinicbot.service;

import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CustomerMemoryRepository;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class CustomerMemoryServiceTest {

    @Test
    public void factsRoundTripAndCannotForgeLines() {
        Map<String, String> facts = CustomerMemoryService.parseFacts("Name=Aina\nInterest=Facial\nbad line\n");
        assertEquals("Aina", facts.get("Name"));
        facts.put("Note", "hello\nName=Hacker");
        String written = CustomerMemoryService.writeFacts(facts);
        assertEquals("Aina", CustomerMemoryService.parseFacts(written).get("Name"));
    }

    @Test
    public void contextBlockShowsReturningCustomer() {
        CustomerMemory memory = new CustomerMemory();
        memory.setLanguage("ms");
        memory.setFacts("Name=Aina\nPreferred day=Saturday\n");
        memory.setLastBooking("Facial on 2026-12-01");
        memory.setInteractionCount(3);
        String block = CustomerMemoryService.contextBlock(memory);
        assertTrue(block.contains("Aina"));
        assertTrue(block.contains("Saturday"));
        assertTrue(block.contains("ms"));
    }

    @Test
    public void memoryIsTenantScoped() {
        CustomerMemoryRepository repo = mock(CustomerMemoryRepository.class);
        CustomerMemory stored = new CustomerMemory();
        stored.setTenantId(1L);
        stored.setWaUser("60123");
        stored.setFacts("Name=Aina\n");
        when(repo.findByTenantIdAndWaUser(1L, "60123")).thenReturn(Optional.of(stored));
        when(repo.findByTenantIdAndWaUser(2L, "60123")).thenReturn(Optional.empty());
        CustomerMemoryService service = new CustomerMemoryService(repo);
        Tenant one = new Tenant(); one.setId(1L);
        Tenant two = new Tenant(); two.setId(2L);
        assertTrue(service.contextFor(one, "60123").contains("Aina"));
        assertEquals("", service.contextFor(two, "60123"));
    }

    @Test
    public void rememberMergesLeadFacts() {
        CustomerMemoryRepository repo = mock(CustomerMemoryRepository.class);
        when(repo.findByTenantIdAndWaUser(any(), any())).thenReturn(Optional.empty());
        when(repo.save(any(CustomerMemory.class))).thenAnswer(inv -> inv.getArgument(0));
        CustomerMemoryService service = new CustomerMemoryService(repo);
        Tenant tenant = new Tenant(); tenant.setId(7L);
        Lead lead = new Lead();
        lead.setWaUser("60199");
        lead.setName("Mei");
        lead.setInterestTreatment("Hair spa");
        lead.setPreferredDay("Sunday");
        CustomerMemory saved = service.remember(tenant, lead, "zh", null);
        assertEquals(Long.valueOf(7L), saved.getTenantId());
        assertTrue(saved.getFacts().contains("Name=Mei"));
        assertEquals("zh", saved.getLanguage());
        assertFalse(saved.getFacts().contains("Budget"));
    }
}
