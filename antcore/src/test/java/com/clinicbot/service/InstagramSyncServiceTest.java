package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InstagramSyncServiceTest {

    private LeadRepository leads;
    private ChatLogRepository chatLogs;
    private SocialCommentRepository comments;
    private SocialPostRepository socialPosts;
    private InstagramSyncService service;
    private Tenant tenant;
    private CompanyChannel channel;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        leads = mock(LeadRepository.class);
        chatLogs = mock(ChatLogRepository.class);
        comments = mock(SocialCommentRepository.class);
        service = new InstagramSyncService(
                mock(CompanyChannelRepository.class), leads, chatLogs, comments,
                socialPosts = mock(SocialPostRepository.class),
                mock(TenantRepository.class), mock(CustomerMessageService.class),
                new AppProperties(), new RestTemplate());
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        channel = new CompanyChannel();
        channel.setAccountId("ig-9");
        channel.setAccountName("@nuvo.clinic");
        channel.setPageId("page-9");
        when(leads.save(any(Lead.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> inv.getArgument(0));
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(comments.findByExternalCommentId(any(String.class))).thenReturn(Optional.empty());
    }

    @Test
    void mediaCommentsCreateInstagramCommentLeadAndSkipOwn() throws Exception {
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        AtomicReference<SocialComment> storedComment = new AtomicReference<SocialComment>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("ig-comment:vivy_zahra")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> {
            storedComment.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "[{\"id\":\"c1\",\"text\":\"Dm\",\"username\":\"vivy_zahra\",\"timestamp\":\"2026-12-21T01:00:00+0000\"},"
                + "{\"id\":\"c2\",\"text\":\"Thanks!\",\"username\":\"nuvo.clinic\",\"timestamp\":\"2026-12-21T02:00:00+0000\"}]";
        int[] r = service.importMediaComments(tenant, channel, "media-1", mapper.readTree(json));
        assertEquals(2, r[0]);
        assertEquals(1, r[1]);
        assertEquals("instagram", stored.get().getChannel());
        assertEquals("@vivy_zahra", stored.get().getName());
        assertEquals("Instagram comment", stored.get().getReferralSource());
        assertEquals(SocialPlatform.INSTAGRAM, storedComment.get().getPlatform());
    }

    @Test
    void importConversationCreatesInstagramLeadAndDedupesMessages() throws Exception {
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("igsid-1")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(chatLogs.existsByTenantIdAndExternalId(7L, "m1")).thenReturn(false, true);
        String json = "{\"id\":\"c1\",\"updated_time\":\"2026-12-22T01:00:00+0000\","
                + "\"participants\":{\"data\":[{\"id\":\"ig-9\",\"name\":\"Nuvo\"},{\"id\":\"igsid-1\",\"name\":\"Mei\"}]},"
                + "\"messages\":{\"data\":[{\"id\":\"m1\",\"message\":\"Hi price?\",\"created_time\":\"2026-12-22T01:00:00+0000\",\"from\":{\"id\":\"igsid-1\"}}]}}";
        int[] first = service.importConversation(tenant, "ig-9", "page-9", mapper.readTree(json));
        int[] second = service.importConversation(tenant, "ig-9", "page-9", mapper.readTree(json));
        assertEquals(1, first[0]);
        assertEquals(1, first[1]);
        assertEquals(0, second[1]);
        assertEquals("instagram", stored.get().getChannel());
        assertEquals("Instagram DM", stored.get().getReferralSource());
    }

    @Test
    void importConversationLongMessageIdAndOneBadRowDoNotLoseTheRest() throws Exception {
        // Nuvo tester DM 2027-01-01: Meta shared 2 conversations, imported
        // 0/0, bare Hibernate DataException. A long opaque message id and
        // one failing row must not lose the other messages or the counts.
        String longId = new String(new char[200]).replace('\0', 'a');
        java.util.List<ChatLog> saved = new java.util.ArrayList<ChatLog>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("igsid-long")))
                .thenReturn(Optional.empty());
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> {
            ChatLog row = inv.getArgument(0);
            if ("bad-row".equals(row.getExternalId())) {
                throw new RuntimeException(
                        "could not execute statement; SQL [n/a]; nested exception is "
                                + "org.hibernate.exception.DataException: could not execute statement",
                        new RuntimeException(
                                "ERROR: value too long for type character varying(128)"));
            }
            saved.add(row);
            return row;
        });
        String json = "{\"id\":\"c-long\",\"updated_time\":\"2027-01-01T13:42:44+0000\","
                + "\"participants\":{\"data\":[{\"id\":\"ig-9\"},{\"id\":\"igsid-long\",\"name\":\"Angeline\"}]},"
                + "\"messages\":{\"data\":["
                + "{\"id\":\"" + longId + "\",\"message\":\"test antcore\",\"created_time\":\"2027-01-01T13:38:00+0000\",\"from\":{\"id\":\"igsid-long\"}},"
                + "{\"id\":\"bad-row\",\"message\":\"boom\",\"created_time\":\"2027-01-01T13:37:00+0000\",\"from\":{\"id\":\"igsid-long\"}}"
                + "]}}";
        java.util.List<String> errors = new java.util.ArrayList<String>();
        int[] r = service.importConversationMessages(tenant, "ig-9", "page-9",
                java.time.Instant.parse("2027-01-01T13:42:44Z"),
                mapper.readTree(json).path("messages").path("data"), errors);
        assertEquals(1, r[0]);
        assertEquals(1, r[1]);
        assertEquals(2, r[2]);
        assertEquals(1, r[7]);
        assertEquals(1, saved.size());
        assertEquals(longId, saved.get(0).getExternalId());
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("value too long"),
                "technical error must name the root cause: " + errors.get(0));
    }

    @Test
    void storedExternalIdHashesOnlyOverlongIds() {
        assertEquals("m1", InstagramSyncService.storedExternalId("m1"));
        String huge = new String(new char[600]).replace('\0', 'b');
        String stored = InstagramSyncService.storedExternalId(huge);
        assertTrue(stored.startsWith("sha256:"));
        assertTrue(stored.length() <= 512);
        assertEquals(stored, InstagramSyncService.storedExternalId(huge));
    }

    @Test
    void importConversationMessagesDerivesCustomerFromFromTo() throws Exception {
        // Two-step flow: messages edge only, no participants expansion.
        // Business-sent newest message: customer is on the "to" side.
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("igsid-2")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "[{\"id\":\"m2\",\"message\":\"Yes can\",\"created_time\":\"2026-12-22T02:00:00+0000\","
                + "\"from\":{\"id\":\"ig-9\",\"username\":\"nuvo.clinic\"},"
                + "\"to\":{\"data\":[{\"id\":\"igsid-2\",\"username\":\"melvis.ho\"}]}},"
                + "{\"id\":\"m1\",\"message\":\"Hi price?\",\"created_time\":\"2026-12-22T01:00:00+0000\","
                + "\"from\":{\"id\":\"igsid-2\",\"username\":\"melvis.ho\"},"
                + "\"to\":{\"data\":[{\"id\":\"ig-9\"}]}}]";
        int[] r = service.importConversationMessages(tenant, "ig-9", "page-9",
                java.time.Instant.parse("2026-12-22T02:00:00Z"), mapper.readTree(json));
        assertEquals(1, r[0]);
        assertEquals(2, r[1]);
        assertEquals("instagram", stored.get().getChannel());
        assertEquals("@melvis.ho", stored.get().getName());
        // No customer side at all -> skipped, no lead.
        int[] none = service.importConversationMessages(tenant, "ig-9", "page-9", null,
                mapper.readTree("[{\"id\":\"m3\",\"message\":\"x\",\"from\":{\"id\":\"ig-9\"}}]"));
        assertEquals(0, none[0]);
    }

    @Test
    void syncNoteExplainsZeroFetched() {
        java.util.Map<String, Object> conv = new java.util.LinkedHashMap<String, Object>();
        conv.put("conversationsFetched", Integer.valueOf(0));
        conv.put("conversations", Integer.valueOf(0));
        conv.put("messagesImported", Integer.valueOf(0));
        conv.put("conversationsSkipped", Integer.valueOf(0));
        String note = InstagramSyncService.syncNote(conv, new java.util.ArrayList<String>());
        assertTrue(note.contains("Meta returned 0 conversation(s)"));
        assertTrue(note.contains("instagram_manage_messages"));
    }

    @Test
    void mediaPostStoresRealLikeAndCommentCounts() throws Exception {
        AtomicReference<SocialPost> stored = new AtomicReference<SocialPost>();
        when(socialPosts.findByTenantIdAndExternalPostId(eq(7L), any(String.class)))
                .thenReturn(Optional.empty());
        when(socialPosts.save(any(SocialPost.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "{\"id\":\"ig-media-1\",\"caption\":\"Glow\","
                + "\"timestamp\":\"2026-12-22T01:00:00+0000\","
                + "\"permalink\":\"https://instagram.com/p/abc\","
                + "\"comments_count\":5,\"like_count\":128}";
        assertTrue(service.upsertMediaPost(tenant, mapper.readTree(json)));
        assertEquals(Integer.valueOf(5), stored.get().getCommentCount());
        assertEquals(Integer.valueOf(128), stored.get().getLikeCount());
    }

    @Test
    void missingDmPermissionOnlyWhenScopesKnownAndLacking() {
        // Nuvo 2026-12-30: IG auto-enabled from a Facebook login that granted
        // instagram_basic only -> media read fine, DM sync silently 0.
        assertTrue(InstagramSyncService.missingDmPermission(
                "public_profile,instagram_basic,pages_show_list,pages_messaging"));
        assertFalse(InstagramSyncService.missingDmPermission(
                "public_profile,instagram_basic,instagram_manage_messages,pages_show_list"));
        // Unknown scopes (legacy rows) must not false-alarm.
        assertFalse(InstagramSyncService.missingDmPermission(null));
        assertFalse(InstagramSyncService.missingDmPermission(""));
        String explained = InstagramSyncService.explainConversationError(
                new IllegalStateException("(#200) Requires instagram_manage_messages permission"));
        assertTrue(explained.contains("Reconnect Facebook as the Page admin"));
        assertTrue(explained.contains("instagram_manage_messages"));
    }

    @Test
    void instagramWebhookDetection() {
        assertTrue(InstagramSyncService.isInstagram(
                "{\"object\":\"instagram\",\"entry\":[{\"id\":\"ig-9\",\"messaging\":[]}]}"));
        assertFalse(InstagramSyncService.isInstagram(
                "{\"object\":\"page\",\"entry\":[{\"id\":\"page-9\",\"messaging\":[]}]}"));
    }

    @Test
    void jobMergeToleratesNullStatusValues() {
        // Nuvo 2026-12-30 23:58: sync result contains nulls (no connection
        // note); job.putAll into ConcurrentHashMap threw bare NPE and the
        // Dashboard showed "NullPointerException".
        java.util.Map<String, Object> job = new java.util.concurrent.ConcurrentHashMap<String, Object>();
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<String, Object>();
        result.put("instagramConnectionNote", null);
        result.put("instagramLastSyncNote", "Meta returned 4 conversation(s)");
        result.put("conversationsFetched", Integer.valueOf(4));
        InstagramSyncService.putAllNonNull(job, result);
        assertEquals("Meta returned 4 conversation(s)", job.get("instagramLastSyncNote"));
        assertEquals(Integer.valueOf(4), job.get("conversationsFetched"));
        assertFalse(job.containsKey("instagramConnectionNote"));
        // Same pattern on the Facebook/Messenger path.
        java.util.Map<String, Object> fbJob = new java.util.concurrent.ConcurrentHashMap<String, Object>();
        FacebookLeadSyncService.putAllNonNull(fbJob, result);
        assertEquals(Integer.valueOf(4), fbJob.get("conversationsFetched"));
        // Bare exception class names never reach the portal.
        String msg = InstagramSyncService.safeMsg(new NullPointerException());
        assertTrue(msg.startsWith("Unexpected sync error"));
        assertTrue(msg.contains("retry Sync"));
    }

    @Test
    void attachmentOnlyAndNullShapedMessagesImport() throws Exception {
        // Sammy-style attachment-only DM + null message/from fields.
        AtomicReference<Lead> stored = new AtomicReference<Lead>();
        AtomicReference<ChatLog> storedLog = new AtomicReference<ChatLog>();
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("igsid-3")))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(leads.save(any(Lead.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> {
            storedLog.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "[{\"id\":\"m9\",\"message\":null,\"created_time\":\"2026-12-24T01:00:00+0000\","
                + "\"from\":{\"id\":\"igsid-3\",\"name\":\"Sammy\"},"
                + "\"to\":{\"data\":[{\"id\":\"ig-9\"}]},"
                + "\"attachments\":{\"data\":[{\"mime_type\":\"image/jpeg\"}]}},"
                + "{\"id\":\"m8\",\"message\":null,\"from\":null,\"to\":null}]";
        int[] r = service.importConversationMessages(tenant, "ig-9", "page-9",
                java.time.Instant.parse("2026-12-24T01:00:00Z"), mapper.readTree(json));
        assertEquals(1, r[0]);
        assertEquals(1, r[1]);
        assertEquals("[image attachment]", storedLog.get().getQuestion());
        assertEquals("Sammy", stored.get().getName());
    }

    @Test
    void leadOnlyConversationDoesNotCountAsImported() throws Exception {
        // Nuvo 2026-12-31: "imported 1 / 0 message(s)" — lead created but
        // no ChatLog, so no Chatbot session. Must report leadOnly, not success.
        when(leads.findByTenantIdAndWaUser(eq(7L), eq("igsid-4")))
                .thenReturn(Optional.empty());
        String json = "[{\"id\":\"m1\",\"message\":\"\",\"created_time\":\"2026-12-31T01:00:00+0000\","
                + "\"from\":{\"id\":\"igsid-4\",\"username\":\"melvis.ho\"},"
                + "\"to\":{\"data\":[{\"id\":\"ig-9\"}]}}]";
        int[] r = service.importConversationMessages(tenant, "ig-9", "page-9",
                java.time.Instant.parse("2026-12-31T01:00:00Z"), mapper.readTree(json));
        assertEquals(0, r[0]);
        assertEquals(0, r[1]);
        assertEquals(1, r[2]);
        assertEquals(1, r[3]);
        assertEquals(1, r[6]);
    }

    @Test
    void syncNoteExplainsOneFetchedZeroMessages() {
        java.util.Map<String, Object> conv = new java.util.LinkedHashMap<String, Object>();
        conv.put("conversationsFetched", Integer.valueOf(1));
        conv.put("conversations", Integer.valueOf(0));
        conv.put("messagesImported", Integer.valueOf(0));
        conv.put("conversationsSkipped", Integer.valueOf(1));
        conv.put("conversationPagesFollowed", Integer.valueOf(0));
        conv.put("conversationVariantsTried", Integer.valueOf(8));
        conv.put("messagesFetched", Integer.valueOf(1));
        conv.put("messagesSkippedEmpty", Integer.valueOf(1));
        conv.put("leadOnlyConversations", Integer.valueOf(1));
        String note = InstagramSyncService.syncNote(conv, new java.util.ArrayList<String>());
        assertTrue(note.contains("Meta returned 1 conversation(s)"));
        assertTrue(note.contains("8 list variant(s)"));
        assertTrue(note.contains("lead(s) created with no readable messages"));
        assertTrue(note.contains("Advanced Access"));
        assertTrue(note.contains("Connected tools"));

        java.util.Map<String, Object> summary =
                InstagramSyncService.lastSyncSummary(note, null, null);
        assertEquals(Integer.valueOf(1), summary.get("conversationsFetched"));
        assertEquals(Integer.valueOf(0), summary.get("conversationsImported"));
        assertEquals(Integer.valueOf(0), summary.get("messagesImported"));
        assertEquals(Integer.valueOf(1), summary.get("conversationsSkipped"));
        assertEquals(Integer.valueOf(8), summary.get("conversationVariantsTried"));
        assertEquals(Integer.valueOf(0), summary.get("conversationPagesFollowed"));
        assertEquals(Integer.valueOf(1), summary.get("messagesFetched"));
        assertEquals(Integer.valueOf(1), summary.get("messagesSkippedEmpty"));
        assertEquals(Integer.valueOf(1), summary.get("leadOnlyConversations"));
        assertTrue(String.valueOf(summary.get("syncedAt")).contains("T"));
    }

    @Test
    void syncConversationsMergesVariantsAndFollowsPaging() throws Exception {
        // Page edge returns 1 (with paging.next to a second), IG edge
        // returns another; folder variants error and must not abort.
        RestTemplate rt = mock(RestTemplate.class);
        InstagramSyncService svc = new InstagramSyncService(
                mock(CompanyChannelRepository.class), leads, chatLogs, comments,
                socialPosts, mock(TenantRepository.class), mock(CustomerMessageService.class),
                new AppProperties(), rt);
        when(leads.findByTenantIdAndWaUser(eq(7L), any(String.class)))
                .thenReturn(Optional.empty());
        String page1 = "{\"data\":[{\"id\":\"c1\",\"updated_time\":\"2026-12-31T01:00:00+0000\"}],"
                + "\"paging\":{\"next\":\"https://graph.facebook.com/v21.0/page-9/conversations?after=abc\"}}";
        String page2 = "{\"data\":[{\"id\":\"c2\",\"updated_time\":\"2026-12-30T01:00:00+0000\"}]}";
        String igList = "{\"data\":[{\"id\":\"c3\",\"updated_time\":\"2026-12-29T01:00:00+0000\"}]}";
        String msgs = "{\"data\":[{\"id\":\"m-c\",\"message\":\"Hi price?\","
                + "\"created_time\":\"2026-12-31T01:00:00+0000\","
                + "\"from\":{\"id\":\"igsid-x\",\"username\":\"melvis.ho\"},"
                + "\"to\":{\"data\":[{\"id\":\"ig-9\"}]}}]}";
        when(rt.getForEntity(any(java.net.URI.class), eq(String.class))).thenAnswer(inv -> {
            String url = inv.getArgument(0).toString();
            if (url.contains("folder=")) {
                throw new RuntimeException("(#100) folder not supported");
            }
            if (url.contains("/messages")) {
                return new org.springframework.http.ResponseEntity<String>(msgs,
                        org.springframework.http.HttpStatus.OK);
            }
            if (url.contains("after=abc")) {
                return new org.springframework.http.ResponseEntity<String>(page2,
                        org.springframework.http.HttpStatus.OK);
            }
            if (url.contains("/ig-9/conversations")) {
                return new org.springframework.http.ResponseEntity<String>(igList,
                        org.springframework.http.HttpStatus.OK);
            }
            return new org.springframework.http.ResponseEntity<String>(page1,
                    org.springframework.http.HttpStatus.OK);
        });
        java.util.Map<String, Object> out = svc.syncConversations(tenant, "ig-9", "page-9", "tok");
        assertEquals(Integer.valueOf(3), out.get("conversationsFetched"));
        assertEquals(Integer.valueOf(1), out.get("conversationsFetchedFromPage"));
        assertTrue(((Integer) out.get("conversationPagesFollowed")).intValue() >= 1);
        assertEquals(Integer.valueOf(8), out.get("conversationVariantsTried"));
        assertTrue(((Integer) out.get("conversationVariantErrors")).intValue() > 0);
        assertEquals(Integer.valueOf(3), out.get("messagesFetched"));
    }
}
