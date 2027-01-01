package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.LeadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StrategyEvidenceServiceTest {

    private SocialInsightsService social;
    private GoogleSearchConsoleService gsc;
    private GoogleBusinessProfileService gbp;
    private GeoReportService geo;
    private LearningDigestService digest;
    private FunnelTrackingService tracking;
    private LeadRepository leads;
    private BookingRequestRepository bookings;
    private CustomerPaymentRepository payments;
    private AdsManagementService ads;
    private StrategyEvidenceService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        social = mock(SocialInsightsService.class);
        gsc = mock(GoogleSearchConsoleService.class);
        gbp = mock(GoogleBusinessProfileService.class);
        geo = mock(GeoReportService.class);
        digest = mock(LearningDigestService.class);
        tracking = mock(FunnelTrackingService.class);
        leads = mock(LeadRepository.class);
        bookings = mock(BookingRequestRepository.class);
        payments = mock(CustomerPaymentRepository.class);
        ads = mock(AdsManagementService.class);
        service = new StrategyEvidenceService(social, gsc, gbp, geo, digest, tracking,
                leads, bookings, payments, ads);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        // Defaults: nothing connected / no data anywhere.
        Map<String, Object> empty = new HashMap<String, Object>();
        empty.put("connected", Boolean.FALSE);
        when(gsc.view(tenant)).thenReturn(empty);
        Map<String, Object> socialEmpty = new HashMap<String, Object>();
        Map<String, Object> fbEmpty = new HashMap<String, Object>();
        fbEmpty.put("connected", Boolean.FALSE);
        fbEmpty.put("metrics", Collections.emptyMap());
        socialEmpty.put("facebook", fbEmpty);
        socialEmpty.put("instagram", new HashMap<String, Object>(fbEmpty));
        when(social.view(tenant)).thenReturn(socialEmpty);
        when(gbp.view(tenant)).thenReturn(new HashMap<String, Object>(empty));
        Map<String, Object> geoEmpty = new HashMap<String, Object>();
        geoEmpty.put("totalChecks", 0);
        when(geo.report(tenant)).thenReturn(geoEmpty);
        Map<String, Object> digestEmpty = new HashMap<String, Object>();
        digestEmpty.put("pendingCount", 0);
        digestEmpty.put("topQuestions", Collections.emptyList());
        when(digest.digestFor(tenant)).thenReturn(digestEmpty);
        Map<String, Object> summary = new HashMap<String, Object>();
        summary.put("counts", new HashMap<String, Long>());
        when(tracking.summary(7L, "en")).thenReturn(summary);
        when(leads.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.<Lead>emptyList());
        when(bookings.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.<BookingRequest>emptyList());
        Map<String,Object> adsEmpty=new HashMap<String,Object>(); adsEmpty.put("status","not-connected"); adsEmpty.put("sample",Boolean.TRUE); when(ads.view(tenant,"last_30d",null)).thenReturn(adsEmpty);
        when(payments.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.<CustomerPayment>emptyList());
    }

    private Map<String, Object> source(StrategyEvidenceService.Evidence evidence, String id) {
        for (Map<String, Object> row : evidence.sources) {
            if (id.equals(row.get("id"))) return row;
        }
        throw new AssertionError("missing source " + id);
    }

    @Test
    void emptyCompanyHasNoEvidenceAndHonestHints() {
        StrategyEvidenceService.Evidence evidence = service.build(tenant);
        assertEquals("", evidence.promptSection);
        assertTrue(evidence.availableIds.isEmpty());
        assertEquals(6, evidence.sources.size());
        assertEquals("not_connected", source(evidence, "seo").get("state"));
        assertTrue(String.valueOf(source(evidence, "seo").get("hint"))
                .contains("Connect Google Search Console"));
        assertTrue(String.valueOf(source(evidence, "geo").get("hint"))
                .contains("Run GEO checks"));
        assertEquals(Boolean.FALSE, source(evidence, "funnel").get("available"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void seoGeoFunnelChatWiredAndGbpApprovalPending() {
        Map<String, Object> seo = new LinkedHashMap<String, Object>();
        seo.put("connected", Boolean.TRUE);
        seo.put("property", "https://nuvoclinic.com.my/");
        Map<String, Object> range90 = new LinkedHashMap<String, Object>();
        range90.put("clicks", 139L);
        range90.put("impressions", 2799L);
        range90.put("ctrPercent", 4.97d);
        range90.put("position", 8.09d);
        seo.put("range90", range90);
        Map<String, Object> query = new LinkedHashMap<String, Object>();
        query.put("query", "skin clinic jb");
        query.put("impressions", 82L);
        query.put("clicks", 3L);
        query.put("ctrPercent", 3.66d);
        query.put("position", 8.0d);
        seo.put("topQueries", Collections.singletonList(query));
        List<Map<String, Object>> daily = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 20; i++) {
            Map<String, Object> day = new HashMap<String, Object>();
            day.put("clicks", i < 10 ? 1L : 3L);
            daily.add(day);
        }
        seo.put("dailySeries", daily);
        when(gsc.view(tenant)).thenReturn(seo);

        Map<String, Object> geoReport = new LinkedHashMap<String, Object>();
        geoReport.put("totalChecks", 10);
        geoReport.put("autoChecks", 10);
        geoReport.put("manualChecks", 0);
        geoReport.put("mentionRate", 20L);
        geoReport.put("citationRate", 0L);
        geoReport.put("visibilityScore", 12L);
        Map<String, Object> engine = new LinkedHashMap<String, Object>();
        engine.put("engine", "CHATGPT");
        engine.put("checks", 5);
        engine.put("mentioned", 1);
        engine.put("cited", 0);
        geoReport.put("byEngine", Collections.singletonList(engine));
        Map<String, Object> readiness = new LinkedHashMap<String, Object>();
        readiness.put("ok", Boolean.FALSE);
        readiness.put("detail", "Add LocalBusiness + FAQPage schema (JSON-LD) to your website.");
        geoReport.put("readiness", Collections.singletonList(readiness));
        when(geo.report(tenant)).thenReturn(geoReport);

        Map<String, Object> gbpView = new HashMap<String, Object>();
        gbpView.put("connected", Boolean.TRUE);
        gbpView.put("needsApproval", Boolean.TRUE);
        gbpView.put("reviews", Collections.emptyList());
        gbpView.put("keywords", Collections.emptyList());
        when(gbp.view(tenant)).thenReturn(gbpView);

        Map<String, Object> summary = new HashMap<String, Object>();
        Map<String, Long> counts = new LinkedHashMap<String, Long>();
        counts.put("AWARE", 100L);
        counts.put("ENGAGE", 50L);
        counts.put("INTEREST", 40L);
        counts.put("BOOKING", 10L);
        counts.put("CONVERTED", 5L);
        summary.put("counts", counts);
        summary.put("conversionRatePercent", 10.0d);
        when(tracking.summary(7L, "en")).thenReturn(summary);
        Lead lead = new Lead();
        lead.setChannel("instagram");
        lead.setConverted(true);
        when(leads.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(lead));
        BookingRequest booking = new BookingRequest();
        booking.setStatus(BookingRequest.CONFIRMED);
        when(bookings.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.singletonList(booking));
        CustomerPayment payment = new CustomerPayment();
        payment.setStatus(CustomerPayment.PAID);
        payment.setAmountSen(29900L);
        Map<String,Object> adsEmpty=new HashMap<String,Object>(); adsEmpty.put("status","not-connected"); adsEmpty.put("sample",Boolean.TRUE); when(ads.view(tenant,"last_30d",null)).thenReturn(adsEmpty);
        when(payments.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.singletonList(payment));

        Map<String, Object> digestView = new HashMap<String, Object>();
        digestView.put("pendingCount", 2);
        digestView.put("unansweredCount", 2);
        digestView.put("correctionsCount", 0);
        digestView.put("topQuestions", Arrays.asList("Do you have parking near TTDI?"));
        when(digest.digestFor(tenant)).thenReturn(digestView);

        StrategyEvidenceService.Evidence evidence = service.build(tenant);
        assertEquals(Arrays.asList("seo", "geo", "funnel", "chat"), evidence.availableIds);
        assertEquals("approval_pending", source(evidence, "gbp").get("state"));
        assertTrue(String.valueOf(source(evidence, "gbp").get("hint"))
                .contains("approval pending"));
        String prompt = evidence.promptSection;
        assertTrue(prompt.contains("139 clicks, 2,799 impressions"));
        assertTrue(prompt.contains("\"skin clinic jb\": 82 impressions, 3 clicks"));
        assertTrue(prompt.contains("SEO OPPORTUNITY"));
        assertTrue(prompt.contains("rising"));
        assertTrue(prompt.contains("Mention rate 20%"));
        assertTrue(prompt.contains("FAQPage schema"));
        assertTrue(prompt.contains("AWARE 100"));
        assertTrue(prompt.contains("instagram 1 leads (1 converted)"));
        assertTrue(prompt.contains("CONFIRMED 1"));
        assertTrue(prompt.contains("RM299.00"));
        assertTrue(prompt.contains("parking near TTDI"));
        assertFalse(prompt.contains("Google Business Profile evidence"));
    }

    @Test
    void gbpDataIncludedOnceSynced() {
        Map<String, Object> gbpView = new LinkedHashMap<String, Object>();
        gbpView.put("connected", Boolean.TRUE);
        gbpView.put("locationTitle", "Nuvo Clinic TTDI");
        Map<String, Object> rating = new LinkedHashMap<String, Object>();
        rating.put("average", 4.8d);
        rating.put("total", 120L);
        gbpView.put("rating", rating);
        Map<String, Object> review = new HashMap<String, Object>();
        review.put("hasReply", Boolean.FALSE);
        gbpView.put("reviews", Collections.singletonList(review));
        Map<String, Object> performance = new LinkedHashMap<String, Object>();
        performance.put("impressionsTotal", 5000L);
        Map<String, Object> metrics = new HashMap<String, Object>();
        metrics.put("WEBSITE_CLICKS", 80L);
        metrics.put("CALL_CLICKS", 25L);
        metrics.put("BUSINESS_DIRECTION_REQUESTS", 40L);
        metrics.put("BUSINESS_CONVERSATIONS", 3L);
        metrics.put("BUSINESS_BOOKINGS", 2L);
        performance.put("metrics", metrics);
        gbpView.put("performance", performance);
        Map<String, Object> keyword = new LinkedHashMap<String, Object>();
        keyword.put("keyword", "aesthetic clinic near me");
        keyword.put("impressions", 0L);
        keyword.put("threshold", 15L);
        gbpView.put("keywords", Collections.singletonList(keyword));
        when(gbp.view(tenant)).thenReturn(gbpView);

        StrategyEvidenceService.Evidence evidence = service.build(tenant);
        assertEquals(Boolean.TRUE, source(evidence, "gbp").get("available"));
        assertTrue(evidence.promptSection.contains("Rating 4.8 from 120 reviews"));
        assertTrue(evidence.promptSection.contains("5,000 Maps/Search views"));
        assertTrue(evidence.promptSection.contains("<15 impressions"));
    }

    @Test
    void socialInsightsCitedWithPercentChanges() {
        Map<String, Object> views = new LinkedHashMap<String, Object>();
        views.put("current", 132900L);
        views.put("previous", 169900L);
        views.put("changePct", -21.8d);
        Map<String, Object> follows = new LinkedHashMap<String, Object>();
        follows.put("current", 35L);
        follows.put("previous", 57L);
        follows.put("changePct", -38.6d);
        Map<String, Object> metrics = new LinkedHashMap<String, Object>();
        metrics.put("views", views);
        metrics.put("follows", follows);
        Map<String, Object> fb = new LinkedHashMap<String, Object>();
        fb.put("connected", Boolean.TRUE);
        fb.put("accountName", "Nuvo Clinic");
        fb.put("metrics", metrics);
        Map<String, Object> women = new LinkedHashMap<String, Object>();
        women.put("label", "Women"); women.put("value", 482L); women.put("percent", 68.4d);
        Map<String, Object> age = new LinkedHashMap<String, Object>();
        age.put("label", "35-44"); age.put("value", 410L); age.put("percent", 58.2d);
        Map<String, Object> city = new LinkedHashMap<String, Object>();
        city.put("label", "Kuala Lumpur, Malaysia"); city.put("value", 185L); city.put("percent", 26.3d);
        Map<String, Object> country = new LinkedHashMap<String, Object>();
        country.put("label", "Malaysia"); country.put("value", 636L); country.put("percent", 90.3d);
        Map<String, Object> demographics = new LinkedHashMap<String, Object>();
        demographics.put("gender", Collections.singletonList(women));
        demographics.put("age", Collections.singletonList(age));
        demographics.put("cities", Collections.singletonList(city));
        demographics.put("countries", Collections.singletonList(country));
        fb.put("demographics", demographics);
        Map<String, Object> postMetrics = new LinkedHashMap<String, Object>();
        postMetrics.put("views", 2000L); postMetrics.put("interactions", 180L);
        Map<String, Object> topPost = new LinkedHashMap<String, Object>();
        topPost.put("mediaType", "REELS"); topPost.put("caption", "Skin booster before and after");
        topPost.put("metrics", postMetrics);
        fb.put("topPosts", Collections.singletonList(topPost));
        Map<String, Object> socialView = new HashMap<String, Object>();
        socialView.put("facebook", fb);
        socialView.put("instagram", new HashMap<String, Object>());
        when(social.view(tenant)).thenReturn(socialView);

        StrategyEvidenceService.Evidence evidence = service.build(tenant);
        assertEquals(Boolean.TRUE, source(evidence, "social").get("available"));
        assertTrue(evidence.availableIds.contains("social"));
        assertTrue(evidence.promptSection.contains("views 132,900 (-21.8%)"));
        assertTrue(evidence.promptSection.contains("follows 35 (-38.6%)"));
        assertTrue(evidence.promptSection.contains("top gender Women 482 (68.4%)"));
        assertTrue(evidence.promptSection.contains("top age 35-44"));
        assertTrue(evidence.promptSection.contains("Kuala Lumpur, Malaysia"));
        assertTrue(evidence.promptSection.contains("best recent content (REELS)"));
        assertTrue(evidence.promptSection.contains("views 2,000"));
    }

    @Test
    void failingSourceNeverBlocksOthers() {
        when(gsc.view(tenant)).thenThrow(new RuntimeException("boom"));
        StrategyEvidenceService.Evidence evidence = service.build(tenant);
        assertEquals("error", source(evidence, "seo").get("state"));
        assertEquals(6, evidence.sources.size());
    }

    @Test
    void adsEvidenceIncludesAccountTotalsTopWorstAndNoAutoSpend() {
        Map<String,Object> view=new HashMap<String,Object>();
        view.put("status","ok"); view.put("sample",Boolean.FALSE);
        view.put("accountName","NUVO CLINIC"); view.put("currency","MYR");
        Map<String,Object> c=new LinkedHashMap<String,Object>();
        c.put("name","PB Serum"); c.put("objective","OUTCOME_LEADS"); c.put("effectiveStatus","ACTIVE");
        c.put("dailyBudget",7500L); c.put("spend","1810.20"); c.put("results",173L); c.put("resultType","Leads");
        c.put("costPerResult",10.46); c.put("reach","18471"); c.put("frequency","2.69");
        c.put("impressions","49695"); c.put("cpm","36.43"); c.put("cpcLink","1.97"); c.put("ctrLink","1.85"); c.put("linkClicks","920");
        view.put("campaigns",Arrays.asList(c)); view.put("adsets",Arrays.asList(c)); view.put("ads",Arrays.asList(c));
        when(ads.view(tenant,"last_30d",null)).thenReturn(view);
        StrategyEvidenceService.Evidence e=service.build(tenant);
        assertTrue(e.availableIds.contains("ads"));
        assertTrue(e.promptSection.contains("NUVO CLINIC"));
        assertTrue(e.promptSection.contains("PB Serum"));
        assertTrue(e.promptSection.contains("cost/result RM10.46"));
        assertTrue(e.promptSection.contains("never auto-spend"));
    }
}
