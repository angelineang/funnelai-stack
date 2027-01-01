package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MarketplaceSampleSeeder;
import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.ExpertProfile;
import com.clinicbot.domain.MarketplaceJob;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ExpertProfileRepository;
import com.clinicbot.repository.ExpertReviewRepository;
import com.clinicbot.repository.MarketplaceJobRepository;
import com.clinicbot.repository.MarketplaceMessageRepository;
import com.clinicbot.repository.MarketplacePaymentRepository;
import com.clinicbot.repository.PlatformAuditLogRepository;
import com.clinicbot.repository.PlatformSettingRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class MarketplaceServiceTest {

    @Test
    void commissionAndDepositMath() {
        assertEquals(1500L, MarketplaceService.commissionSen(10000L, 15));
        assertEquals(0L, MarketplaceService.commissionSen(10000L, 0));
        assertEquals(5000L, MarketplaceService.depositSen(10000L, 50));
        // Odd sen: deposit rounds up, never exceeds the quote.
        assertEquals(5001L, MarketplaceService.depositSen(10001L, 50));
        assertEquals(10000L, MarketplaceService.depositSen(10000L, 100));
        assertEquals("123.45", MarketplaceService.rm(12345L));
    }

    @Test
    void onlyApprovedVerifiedExpertsAreListed() {
        ExpertProfile approved = expert(1L, ExpertProfile.APPROVED, true);
        ExpertProfile pending = expert(2L, ExpertProfile.PENDING, true);
        ExpertProfile unverified = expert(3L, ExpertProfile.APPROVED, false);
        ExpertProfile suspended = expert(4L, ExpertProfile.SUSPENDED, true);
        List<ExpertProfile> listed = MarketplaceService.filterExperts(
                Arrays.asList(approved, pending, unverified, suspended),
                null, null, null, null, false, null);
        assertEquals(1, listed.size());
        assertEquals(Long.valueOf(1L), listed.get(0).getId());
    }

    @Test
    void browseFiltersSearchCategoryLanguageRateAvailability() {
        ExpertProfile a = expert(1L, ExpertProfile.APPROVED, true);
        a.setDisplayName("Aisha Rahman");
        a.setSkills("Facebook Ads,SEO");
        a.setCategories("ads-marketing");
        a.setLanguages("en,ms");
        a.setHourlyRateSen(Long.valueOf(15000L));
        ExpertProfile b = expert(2L, ExpertProfile.APPROVED, true);
        b.setDisplayName("Ben Tan");
        b.setSkills("Logo design");
        b.setCategories("design");
        b.setLanguages("en,zh");
        b.setHourlyRateSen(Long.valueOf(8000L));
        b.setAvailability(ExpertProfile.BUSY);
        a.setLocation("Kuala Lumpur");
        a.setRemote(true);
        b.setLocation("Penang");
        List<ExpertProfile> all = Arrays.asList(a, b);

        assertEquals(1, MarketplaceService.filterExperts(all, "facebook", null, null, null, false, null).size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, "design", null, null, false, null).size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, "ms", null, false, null).size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null,
                Long.valueOf(10000L), false, null).size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, true, null).size());
        assertEquals(0, MarketplaceService.filterExperts(all, "no-such-skill", null, null, null, false, null).size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, false, "kuala lumpur").size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, false, "Penang").size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, false, "__remote").size());
        assertEquals(0, MarketplaceService.filterExperts(all, null, null, null, null, false, "Johor Bahru").size());
        // Typeable location: partial text, Google-style formatted value, Remote word.
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, false, "kuala").size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, false, "Kuala Lumpur, Malaysia").size());
        assertEquals(1, MarketplaceService.filterExperts(all, null, null, null, null, false, "Remote").size());
    }

    @Test
    void payoutAccountMasking() {
        assertEquals("••••6789", MarketplaceService.maskAccount("1234-5678-9"));
        assertEquals("••••", MarketplaceService.maskAccount("12"));
        assertNull(MarketplaceService.maskAccount(null));
    }

    @Test
    void configJsonParsing() {
        assertEquals(20, MarketplaceService.jsonInt(
                "{\"commissionPercent\":20,\"depositPercent\":30}", "commissionPercent", 15));
        assertEquals(15, MarketplaceService.jsonInt(null, "commissionPercent", 15));
        assertEquals(50, MarketplaceService.jsonInt("{}", "depositPercent", 50));
    }

    @Test
    void publicViewNeverLeaksContactKycOrPayout() {
        MarketplaceService service = service();
        ExpertProfile e = expert(1L, ExpertProfile.APPROVED, true);
        e.setEmail("secret@example.com");
        e.setPhone("+60123456789");
        e.setWhatsapp("+60123456789");
        e.setKycDocRef("https://private.example/ic");
        Map<String, Object> view = service.expertPublicView(e);
        assertFalse(view.containsKey("email"));
        assertFalse(view.containsKey("phone"));
        assertFalse(view.containsKey("whatsapp"));
        assertFalse(view.containsKey("kycDocRef"));
        assertFalse(view.containsKey("payoutAccountMasked"));
        assertEquals(Boolean.TRUE, view.get("contactMasked"));
    }

    @Test
    void hireQuoteAcceptMockPayRevealsContactAndConfirmReleasesPayout() {
        ExpertProfileRepository experts = Mockito.mock(ExpertProfileRepository.class);
        MarketplaceJobRepository jobs = Mockito.mock(MarketplaceJobRepository.class);
        MarketplaceMessageRepository messages = Mockito.mock(MarketplaceMessageRepository.class);
        MarketplacePaymentRepository payments = Mockito.mock(MarketplacePaymentRepository.class);
        ExpertReviewRepository reviews = Mockito.mock(ExpertReviewRepository.class);
        PlatformSettingRepository settings = Mockito.mock(PlatformSettingRepository.class);
        PlatformAuditLogRepository audit = Mockito.mock(PlatformAuditLogRepository.class);
        ModelKeyCrypto crypto = Mockito.mock(ModelKeyCrypto.class);
        AppProperties app = new AppProperties();
        app.getMockPayment().setEnabled(true);
        MarketplaceMailer mailer = Mockito.mock(MarketplaceMailer.class);
        when(mailer.configured()).thenReturn(false);
        MarketplaceService service = new MarketplaceService(experts, jobs, messages, payments,
                reviews, settings, audit, crypto, new PaymentProperties(), app, mailer);

        ExpertProfile expert = expert(7L, ExpertProfile.APPROVED, true);
        expert.setEmail("expert@example.com");
        expert.setPhone("+60120000000");
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(3L));
        tenant.setCode("acme");
        tenant.setName("Acme");

        when(experts.findById(7L)).thenReturn(Optional.of(expert));
        when(settings.findById(any())).thenReturn(Optional.empty());
        when(reviews.findByJobId(any())).thenReturn(Optional.empty());
        when(jobs.save(any(MarketplaceJob.class))).thenAnswer(inv -> {
            MarketplaceJob job = inv.getArgument(0);
            if (job.getId() == null) job.setId(Long.valueOf(11L));
            return job;
        });
        when(payments.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(messages.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(experts.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> hireBody = new HashMap<String, Object>();
        hireBody.put("expertId", Long.valueOf(7L));
        hireBody.put("title", "Run our FB ads");
        hireBody.put("brief", "Set up and manage Facebook ads for one month.");
        hireBody.put("budgetRm", "1000");
        Map<String, Object> hired = service.hire(tenant, "owner@acme.test", hireBody);
        assertEquals(MarketplaceJob.REQUESTED, hired.get("status"));
        assertEquals(Boolean.FALSE, hired.get("contactRevealed"));
        assertFalse(hired.containsKey("contact"));

        // Capture the job the service created so later steps act on it.
        final MarketplaceJob[] box = new MarketplaceJob[1];
        Mockito.verify(jobs, Mockito.atLeastOnce()).save(Mockito.argThat(job -> {
            box[0] = job;
            return true;
        }));
        MarketplaceJob job = box[0];
        when(jobs.findById(11L)).thenReturn(Optional.of(job));

        Map<String, Object> quoteBody = new HashMap<String, Object>();
        quoteBody.put("quoteRm", "1000");
        Map<String, Object> quoted = service.quote(expert, 11L, quoteBody);
        assertEquals(MarketplaceJob.QUOTED, quoted.get("status"));

        Map<String, Object> accepted = service.acceptQuote(tenant, "owner@acme.test", 11L);
        assertEquals(MarketplaceJob.ACCEPTED, accepted.get("status"));
        assertEquals(Long.valueOf(50000L), accepted.get("depositSen"));
        assertEquals(Long.valueOf(15000L), accepted.get("commissionSen"));
        assertEquals(Long.valueOf(85000L), accepted.get("expertNetSen"));
        assertFalse(accepted.containsKey("contact"));

        Map<String, Object> paid = service.pay(tenant, "owner@acme.test", 11L, "DEPOSIT");
        assertEquals(MarketplaceJob.IN_PROGRESS, paid.get("status"));
        assertEquals(Boolean.TRUE, paid.get("mockPayment"));
        assertTrue(paid.containsKey("contact"));

        Map<String, Object> deliverBody = new HashMap<String, Object>();
        deliverBody.put("note", "Campaigns live, report attached.");
        deliverBody.put("attachmentUrl", "https://example.com/report");
        assertEquals(MarketplaceJob.DELIVERED, service.deliver(expert, 11L, deliverBody).get("status"));

        Map<String, Object> confirmed = service.confirmDelivery(tenant, "owner@acme.test", 11L);
        assertEquals(MarketplaceJob.CONFIRMED, confirmed.get("status"));
        // Balance not paid yet: payout must not be due.
        assertEquals(MarketplaceJob.PAYOUT_NOT_DUE, confirmed.get("payoutStatus"));

        service.pay(tenant, "owner@acme.test", 11L, "BALANCE");
        assertEquals(MarketplaceJob.PAYOUT_DUE, job.getPayoutStatus());

        Map<String, Object> reviewBody = new HashMap<String, Object>();
        reviewBody.put("rating", Integer.valueOf(5));
        reviewBody.put("text", "Great work");
        service.review(tenant, "owner@acme.test", 11L, reviewBody);
        assertEquals(5, expert.getRatingSum());
        assertEquals(1, expert.getRatingCount());

        Map<String, Object> payoutBody = new HashMap<String, Object>();
        payoutBody.put("reference", "IBG-123");
        Map<String, Object> paidOut = service.adminMarkPayout("admin@antcore.ai", 11L, payoutBody);
        assertEquals(MarketplaceJob.PAYOUT_PAID, paidOut.get("payoutStatus"));
    }

    @Test
    void approveBlockedWithoutKycOrVerifiedEmail() {
        ExpertProfileRepository experts = Mockito.mock(ExpertProfileRepository.class);
        MarketplaceService service = new MarketplaceService(experts,
                Mockito.mock(MarketplaceJobRepository.class),
                Mockito.mock(MarketplaceMessageRepository.class),
                Mockito.mock(MarketplacePaymentRepository.class),
                Mockito.mock(ExpertReviewRepository.class),
                Mockito.mock(PlatformSettingRepository.class),
                Mockito.mock(PlatformAuditLogRepository.class),
                Mockito.mock(ModelKeyCrypto.class),
                new PaymentProperties(), new AppProperties(),
                Mockito.mock(MarketplaceMailer.class));
        ExpertProfile noKyc = expert(1L, ExpertProfile.PENDING, true);
        when(experts.findById(1L)).thenReturn(Optional.of(noKyc));
        assertThrows(IllegalStateException.class, () ->
                service.adminExpertDecision("admin", 1L, "approve", new HashMap<String, Object>()));
        ExpertProfile unverified = expert(2L, ExpertProfile.PENDING, false);
        unverified.setKycStatus(ExpertProfile.KYC_SUBMITTED);
        unverified.setKycDocRef("doc-ref");
        when(experts.findById(2L)).thenReturn(Optional.of(unverified));
        assertThrows(IllegalStateException.class, () ->
                service.adminExpertDecision("admin", 2L, "approve", new HashMap<String, Object>()));
    }

    @Test
    void sampleExpertCannotBeHiredAndSeederIsIdempotent() {
        ExpertProfileRepository experts = Mockito.mock(ExpertProfileRepository.class);
        MarketplaceService service = new MarketplaceService(experts,
                Mockito.mock(MarketplaceJobRepository.class),
                Mockito.mock(MarketplaceMessageRepository.class),
                Mockito.mock(MarketplacePaymentRepository.class),
                Mockito.mock(ExpertReviewRepository.class),
                Mockito.mock(PlatformSettingRepository.class),
                Mockito.mock(PlatformAuditLogRepository.class),
                Mockito.mock(ModelKeyCrypto.class),
                new PaymentProperties(), new AppProperties(),
                Mockito.mock(MarketplaceMailer.class));
        ExpertProfile sample = expert(9L, ExpertProfile.APPROVED, true);
        sample.setSample(true);
        when(experts.findById(9L)).thenReturn(Optional.of(sample));
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("expertId", Long.valueOf(9L));
        body.put("title", "Ads");
        body.put("brief", "Please run our ads for a month.");
        assertThrows(IllegalStateException.class, () ->
                service.hire(new Tenant(), "owner@test", body));
        assertEquals(Boolean.TRUE, service.expertPublicView(sample).get("isSample"));

        // Seeder: first run inserts 8, second run inserts none.
        java.util.Set<String> emails = new java.util.HashSet<String>();
        when(experts.findByEmailIgnoreCase(any(String.class))).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            return emails.contains(email) ? Optional.of(new ExpertProfile()) : Optional.empty();
        });
        when(experts.save(any(ExpertProfile.class))).thenAnswer(inv -> {
            ExpertProfile e = inv.getArgument(0);
            emails.add(e.getEmail());
            assertTrue(e.isSample());
            return e;
        });
        MarketplaceSampleSeeder seeder = new MarketplaceSampleSeeder(experts);
        seeder.run();
        assertEquals(8, emails.size());
        seeder.run();
        assertEquals(8, emails.size());
    }

    private static ExpertProfile expert(Long id, String status, boolean verified) {
        ExpertProfile e = new ExpertProfile();
        e.setId(id);
        e.setEmail("expert" + id + "@example.com");
        e.setDisplayName("Expert " + id);
        e.setHeadline("Specialist");
        e.setCategories("ads-marketing");
        e.setSkills("Ads");
        e.setLanguages("en");
        e.setHourlyRateSen(Long.valueOf(10000L));
        e.setStatus(status);
        e.setEmailVerified(verified);
        return e;
    }

    private static MarketplaceService service() {
        return new MarketplaceService(
                Mockito.mock(ExpertProfileRepository.class),
                Mockito.mock(MarketplaceJobRepository.class),
                Mockito.mock(MarketplaceMessageRepository.class),
                Mockito.mock(MarketplacePaymentRepository.class),
                Mockito.mock(ExpertReviewRepository.class),
                Mockito.mock(PlatformSettingRepository.class),
                Mockito.mock(PlatformAuditLogRepository.class),
                Mockito.mock(ModelKeyCrypto.class),
                new PaymentProperties(), new AppProperties(),
                Mockito.mock(MarketplaceMailer.class));
    }
}
