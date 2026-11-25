package com.clinicbot.service;

import com.clinicbot.domain.HireRequest;
import com.clinicbot.domain.HireStatus;
import com.clinicbot.domain.MarketplaceListing;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.HireRequestRepository;
import com.clinicbot.repository.MarketplaceListingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MarketplaceService {

    private final MarketplaceListingRepository listingRepository;
    private final HireRequestRepository hireRequestRepository;

    public MarketplaceService(MarketplaceListingRepository listingRepository,
                              HireRequestRepository hireRequestRepository) {
        this.listingRepository = listingRepository;
        this.hireRequestRepository = hireRequestRepository;
    }

    @Transactional
    public void ensureSample(Tenant tenant) {
        if (tenant == null || !"demo-clinic".equals(tenant.getCode())) {
            return;
        }
        if (listingRepository.countByTenantId(tenant.getId()) > 0) {
            return;
        }
        save(tenant.getId(), "sarah-lim", "Sarah Lim", "Digital Marketing Specialist", "4.9", 150,
                "FB Ads, Google Ads, SEO", "EN, BM, \u4e2d\u6587", true);
        save(tenant.getId(), "ahmad-razak", "Ahmad Razak", "Social Media Manager", "4.8", 120,
                "Content, TikTok, Instagram", "BM, EN", true);
        save(tenant.getId(), "mei-ling-wong", "Mei Ling Wong", "XHS/Redbook Expert", "4.9", 180,
                "XHS, Redbook, \u5c0f\u7ea2\u4e66 Content", "\u4e2d\u6587, EN, BM", true);
        save(tenant.getId(), "raj-kumar", "Raj Kumar", "CRM & Automation Expert", "4.7", 200,
                "HubSpot, Zoho, ManyChat", "EN, BM, Tamil", false);
        save(tenant.getId(), "nurul-aisyah", "Nurul Aisyah", "AI Strategy Consultant", "5", 250,
                "AI Strategy, Funnel Design, Analytics", "BM, EN", true);
        save(tenant.getId(), "jason-tan", "Jason Tan", "Video Content Creator", "4.8", 100,
                "Video, Reels, Editing", "EN, \u4e2d\u6587, BM", true);
    }

    @Transactional
    public Map<String, Object> view(Tenant tenant) {
        ensureSample(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("source", "sample");
        out.put("listings", toListingRows(listingRepository.findByTenantIdOrderByIdAsc(tenant.getId())));
        out.put("requests", toRequestRows(hireRequestRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())));
        out.put("paymentTaken", Boolean.FALSE);
        return out;
    }

    @Transactional
    public Map<String, Object> hire(Tenant tenant, String listingCode) {
        if (listingCode == null || listingCode.trim().isEmpty()) {
            throw new IllegalArgumentException("A person is required.");
        }
        ensureSample(tenant);
        MarketplaceListing listing = listingRepository.findByTenantIdAndCode(tenant.getId(), listingCode.trim())
                .orElseThrow(() -> new IllegalArgumentException("That person is not listed for this company."));
        if (!listing.isAvailable()) {
            throw new IllegalStateException("This person is unavailable. No hire was created.");
        }
        HireRequest request = new HireRequest();
        request.setTenantId(tenant.getId());
        request.setListingId(listing.getId());
        request.setListingCode(listing.getCode());
        request.setPersonName(listing.getName());
        request.setStatus(HireStatus.REQUESTED);
        request.setPaymentTaken(false);
        HireRequest saved = hireRequestRepository.save(request);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", saved.getId());
        out.put("listingCode", saved.getListingCode());
        out.put("name", saved.getPersonName());
        out.put("status", saved.getStatus().name());
        out.put("paymentTaken", Boolean.FALSE);
        out.put("message", "Hire request saved. No payment was taken.");
        return out;
    }

    private void save(Long tenantId, String code, String name, String role, String rating, int price,
                      String skills, String languages, boolean available) {
        MarketplaceListing row = new MarketplaceListing();
        row.setTenantId(tenantId);
        row.setCode(code);
        row.setName(name);
        row.setRole(role);
        row.setRating(rating);
        row.setPricePerHourRm(price);
        row.setSkills(skills);
        row.setLanguages(languages);
        row.setAvailable(available);
        row.setSource("sample");
        listingRepository.save(row);
    }

    private static List<Map<String, Object>> toListingRows(List<MarketplaceListing> listings) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (MarketplaceListing listing : listings) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("code", listing.getCode());
            row.put("name", listing.getName());
            row.put("role", listing.getRole());
            row.put("rating", listing.getRating());
            row.put("pricePerHourRm", listing.getPricePerHourRm());
            row.put("skills", split(listing.getSkills()));
            row.put("languages", split(listing.getLanguages()));
            row.put("available", listing.isAvailable());
            row.put("source", listing.getSource());
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> toRequestRows(List<HireRequest> requests) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (HireRequest request : requests) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", request.getId());
            row.put("listingCode", request.getListingCode());
            row.put("name", request.getPersonName());
            row.put("status", request.getStatus().name());
            row.put("paymentTaken", Boolean.FALSE);
            row.put("createdAt", request.getCreatedAt());
            rows.add(row);
        }
        return rows;
    }

    private static List<String> split(String raw) {
        List<String> parts = new ArrayList<String>();
        if (raw == null || raw.trim().isEmpty()) {
            return parts;
        }
        for (String part : Arrays.asList(raw.split(","))) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                parts.add(trimmed);
            }
        }
        return parts;
    }
}
