package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.CommentDmRule;
import com.clinicbot.domain.CommentDmRun;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CommentDmRuleRepository;
import com.clinicbot.repository.CommentDmRunRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class CommentDmServiceTest {

    private final CommentDmRuleRepository ruleRepo = mock(CommentDmRuleRepository.class);
    private final CommentDmRunRepository runRepo = mock(CommentDmRunRepository.class);
    private final SocialCommentRepository commentRepo = mock(SocialCommentRepository.class);
    private final LeadRepository leadRepo = mock(LeadRepository.class);
    private final BookingRequestRepository bookingRepo = mock(BookingRequestRepository.class);
    private final CompanyChannelRepository channelRepo = mock(CompanyChannelRepository.class);
    private final TenantRepository tenantRepo = mock(TenantRepository.class);
    private final SocialCommentService socialComments = mock(SocialCommentService.class);

    private final Map<String, CommentDmRun> runsByComment = new HashMap<String, CommentDmRun>();
    private final List<Lead> savedLeads = new ArrayList<Lead>();

    private CommentDmService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        AppProperties app = new AppProperties();
        app.getMockMeta().setEnabled(true);
        app.getMockSocial().setEnabled(true);
        service = new CommentDmService(ruleRepo, runRepo, commentRepo, leadRepo, bookingRepo,
                channelRepo, tenantRepo, socialComments, app, new MetaProperties(),
                new RestTemplate());
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setName("Demo");

        when(runRepo.findByTenantIdAndExternalCommentId(anyLong(), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(runsByComment.get(inv.getArgument(1))));
        when(runRepo.save(any(CommentDmRun.class))).thenAnswer(inv -> {
            CommentDmRun run = inv.getArgument(0);
            if (run.getId() == null) {
                run.setId(Long.valueOf(runsByComment.size() + 1L));
            }
            runsByComment.put(run.getExternalCommentId(), run);
            return run;
        });
        when(runRepo.countByTenantIdAndDmStatusAndDmSentAtGreaterThanEqual(
                anyLong(), anyString(), any(Instant.class))).thenReturn(0L);
        when(channelRepo.findByTenantIdAndPlatform(anyLong(), anyString()))
                .thenReturn(Optional.empty());
        when(leadRepo.findByTenantIdAndWaUser(anyLong(), anyString()))
                .thenReturn(Optional.empty());
        when(leadRepo.save(any(Lead.class))).thenAnswer(inv -> {
            Lead lead = inv.getArgument(0);
            if (lead.getId() == null) {
                lead.setId(99L);
            }
            savedLeads.add(lead);
            return lead;
        });
    }

    private CommentDmRule rule() {
        CommentDmRule rule = new CommentDmRule();
        rule.setId(3L);
        rule.setTenantId(7L);
        rule.setName("Price DM");
        rule.setChannel(CommentDmRule.CHANNEL_BOTH);
        rule.setKeyword("PRICE");
        rule.setMatchType(CommentDmRule.MATCH_CONTAINS);
        rule.setPostScope(CommentDmRule.SCOPE_ALL);
        rule.setPublicReplyTemplate("Hi {name}, check your inbox!");
        rule.setDmMessage("Hi {name}, here is the price list:");
        rule.setDmLink("https://example.com/prices");
        rule.setCaptureLead(true);
        rule.setCrmTag("price-lead");
        rule.setRateLimitPerHour(30);
        rule.setEnabled(true);
        return rule;
    }

    private SocialComment comment(String id, String text, boolean fromPage, Instant at) {
        SocialComment comment = new SocialComment();
        comment.setId(11L);
        comment.setTenantId(7L);
        comment.setPlatform(SocialPlatform.FACEBOOK);
        comment.setExternalPostId("page_123");
        comment.setExternalCommentId(id);
        comment.setAuthorId("user-42");
        comment.setAuthorName("Aisha Rahman");
        comment.setMessage(text);
        comment.setFromPage(fromPage);
        comment.setReplyStatus(SocialCommentStatus.PENDING);
        comment.setCommentedAt(at);
        return comment;
    }

    private void stubPending(CommentDmRule rule, SocialComment... comments) {
        when(ruleRepo.findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(7L))
                .thenReturn(Collections.singletonList(rule));
        when(commentRepo.findByTenantIdAndReplyStatusInOrderByCommentedAtAsc(
                eq(7L), anyCollection(), any(Pageable.class)))
                .thenReturn(Arrays.asList(comments));
    }

    @Test
    void containsAndExactMatching() {
        assertTrue(CommentDmService.keywordMatches("CONTAINS", "PRICE", "price please!"));
        assertTrue(CommentDmService.keywordMatches("CONTAINS", "price", "What is the PRICE?"));
        assertFalse(CommentDmService.keywordMatches("CONTAINS", "PRICE", "how much?"));
        assertTrue(CommentDmService.keywordMatches("EXACT", "PRICE", " price! "));
        assertFalse(CommentDmService.keywordMatches("EXACT", "PRICE", "price please"));
        assertFalse(CommentDmService.keywordMatches("CONTAINS", "", "price"));
    }

    @Test
    void channelAndPostScopeGateMatching() {
        CommentDmRule rule = rule();
        rule.setChannel(CommentDmRule.CHANNEL_INSTAGRAM);
        assertFalse(CommentDmService.ruleMatches(rule, "FACEBOOK", "page_123", "PRICE"));
        assertTrue(CommentDmService.ruleMatches(rule, "INSTAGRAM", "media1", "PRICE"));
        rule.setChannel(CommentDmRule.CHANNEL_BOTH);
        rule.setPostScope(CommentDmRule.SCOPE_SPECIFIC);
        rule.setExternalPostId("page_999");
        assertFalse(CommentDmService.ruleMatches(rule, "FACEBOOK", "page_123", "PRICE"));
        assertTrue(CommentDmService.ruleMatches(rule, "FACEBOOK", "page_999", "PRICE"));
    }

    @Test
    void renderVariablesAndLink() {
        assertEquals("Hi Aisha, check your inbox!",
                CommentDmService.render("Hi {name}, check your inbox!", "Aisha Rahman",
                        "PRICE", "https://x.co", false));
        assertEquals("Hi Aisha:\nhttps://x.co",
                CommentDmService.render("Hi {name}:", "Aisha Rahman", "PRICE",
                        "https://x.co", true));
        assertEquals("Go https://x.co now",
                CommentDmService.render("Go {link} now", "Aisha", "PRICE",
                        "https://x.co", true));
    }

    @Test
    void createRuleValidates() {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", "Price DM");
        body.put("keyword", "PRICE");
        body.put("dmMessage", "Hello");
        body.put("dmLink", "not-a-link");
        assertThrows(IllegalArgumentException.class, () -> service.createRule(tenant, body));

        body.put("dmLink", "https://example.com");
        body.put("postScope", "SPECIFIC");
        assertThrows(IllegalArgumentException.class, () -> service.createRule(tenant, body));
    }

    @Test
    void runPendingSendsDmPublicReplyAndCapturesLead() {
        SocialComment comment = comment("c1", "PRICE please", false, Instant.now());
        stubPending(rule(), comment);

        Map<String, Object> summary = service.runPending(tenant, 25);

        assertEquals(Integer.valueOf(1), summary.get("matched"));
        assertEquals(Integer.valueOf(1), summary.get("sent"));
        assertEquals(Integer.valueOf(1), summary.get("leadsCaptured"));
        CommentDmRun run = runsByComment.get("c1");
        assertEquals(CommentDmRun.SENT, run.getStatus());
        assertEquals(CommentDmRun.DELIVERY_SENT, run.getDmStatus());
        assertEquals(CommentDmRun.DELIVERY_SENT, run.getPublicReplyStatus());
        assertTrue(run.isMock());
        assertEquals(Long.valueOf(99L), run.getLeadId());
        assertEquals(1, savedLeads.size());
        assertEquals("fb-comment:user-42", savedLeads.get(0).getWaUser());
        assertEquals("facebook", savedLeads.get(0).getChannel());
        assertEquals("price-lead", savedLeads.get(0).getCrmTags());
        ArgumentCaptor<String> publicText = ArgumentCaptor.forClass(String.class);
        verify(socialComments).postTemplateReply(eq(tenant), eq(comment), publicText.capture());
        assertEquals("Hi Aisha, check your inbox!", publicText.getValue());
    }

    @Test
    void dedupeSecondRunNeverSendsAgain() {
        SocialComment comment = comment("c1", "PRICE", false, Instant.now());
        stubPending(rule(), comment);
        service.runPending(tenant, 25);
        Map<String, Object> second = service.runPending(tenant, 25);
        assertEquals(Integer.valueOf(1), second.get("skippedDuplicate"));
        assertEquals(Integer.valueOf(0), second.get("sent"));
        assertEquals(1, runsByComment.get("c1").getAttempts());
    }

    @Test
    void ownAccountCommentIsSkipped() {
        SocialComment comment = comment("c-own", "PRICE", true, Instant.now());
        stubPending(rule(), comment);
        Map<String, Object> summary = service.runPending(tenant, 25);
        assertEquals(Integer.valueOf(1), summary.get("skippedOwn"));
        assertEquals(CommentDmRun.SKIPPED_OWN, runsByComment.get("c-own").getStatus());
        verify(socialComments, never()).postTemplateReply(any(), any(), anyString());
        assertTrue(savedLeads.isEmpty());
    }

    @Test
    void rateLimitHoldsDmForRetry() {
        when(runRepo.countByTenantIdAndDmStatusAndDmSentAtGreaterThanEqual(
                anyLong(), anyString(), any(Instant.class))).thenReturn(30L);
        SocialComment comment = comment("c1", "PRICE", false, Instant.now());
        stubPending(rule(), comment);
        Map<String, Object> summary = service.runPending(tenant, 25);
        assertEquals(Integer.valueOf(1), summary.get("rateLimited"));
        assertEquals(CommentDmRun.RATE_LIMITED, runsByComment.get("c1").getStatus());
        verify(socialComments, never()).postTemplateReply(any(), any(), anyString());
    }

    @Test
    void oldCommentDmFailsHonestlyButPublicReplyStillGoes() {
        SocialComment comment = comment("c-old", "PRICE", false,
                Instant.now().minusSeconds(8L * 24L * 3600L));
        stubPending(rule(), comment);
        Map<String, Object> summary = service.runPending(tenant, 25);
        assertEquals(Integer.valueOf(1), summary.get("partial"));
        CommentDmRun run = runsByComment.get("c-old");
        assertEquals(CommentDmRun.DELIVERY_FAILED, run.getDmStatus());
        assertEquals(CommentDmRun.DELIVERY_SENT, run.getPublicReplyStatus());
        assertTrue(run.getErrorMessage().contains("older than 7 days"));
    }

    @Test
    void simulatorSendsNothing() {
        when(ruleRepo.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.singletonList(rule()));
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("channel", "FACEBOOK");
        body.put("commentText", "price?");
        body.put("authorName", "Aisha Rahman");
        Map<String, Object> out = service.simulate(tenant, body);
        assertEquals(Long.valueOf(3L), out.get("wouldFireRuleId"));
        List<?> results = (List<?>) out.get("results");
        Map<?, ?> first = (Map<?, ?>) results.get(0);
        assertEquals(Boolean.TRUE, first.get("matched"));
        assertEquals("Hi Aisha, here is the price list:\nhttps://example.com/prices",
                first.get("dmMessage"));
        assertTrue(runsByComment.isEmpty());
        verify(socialComments, never()).postTemplateReply(any(), any(), anyString());
    }

    @Test
    void statsCountTriggeredDmLeadsBookings() {
        CommentDmRun sent = new CommentDmRun();
        sent.setStatus(CommentDmRun.SENT);
        sent.setDmStatus(CommentDmRun.DELIVERY_SENT);
        sent.setLeadId(99L);
        CommentDmRun failed = new CommentDmRun();
        failed.setStatus(CommentDmRun.FAILED);
        failed.setDmStatus(CommentDmRun.DELIVERY_FAILED);
        CommentDmRun own = new CommentDmRun();
        own.setStatus(CommentDmRun.SKIPPED_OWN);
        when(runRepo.findByTenantIdAndRuleId(7L, 3L))
                .thenReturn(Arrays.asList(sent, failed, own));
        when(bookingRepo.countByTenantIdAndLeadIdInAndStatusNotIn(
                eq(7L), anyCollection(), anyCollection())).thenReturn(2L);

        Map<String, Object> stats = service.statsFor(tenant, 3L);
        assertEquals(Long.valueOf(2L), stats.get("triggered"));
        assertEquals(Long.valueOf(1L), stats.get("dmSent"));
        assertEquals(Long.valueOf(1L), stats.get("leads"));
        assertEquals(Long.valueOf(2L), stats.get("bookings"));
        assertEquals(Long.valueOf(1L), stats.get("failed"));
    }
}
