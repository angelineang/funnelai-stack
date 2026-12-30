package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SocialCommentServiceTest {

    private SocialCommentRepository comments;
    private SocialPostRepository posts;
    private SocialCommentService service;
    private Tenant tenant;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        comments = mock(SocialCommentRepository.class);
        posts = mock(SocialPostRepository.class);
        service = new SocialCommentService(comments, posts,
                mock(CompanyChannelRepository.class), mock(TenantRepository.class),
                new MetaProperties(), new AppProperties(),
                mock(RagService.class), mock(TelemetryService.class), new RestTemplate());
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(posts.save(any(SocialPost.class))).thenAnswer(inv -> inv.getArgument(0));
        when(comments.findByExternalCommentId(any(String.class))).thenReturn(Optional.empty());
        when(posts.findByTenantIdAndExternalPostId(eq(7L), any(String.class)))
                .thenReturn(Optional.empty());
    }

    @Test
    void realFeedPostUpsertedWithPermalinkThumbnailAndCommentCount() throws Exception {
        AtomicReference<SocialPost> stored = new AtomicReference<SocialPost>();
        when(posts.save(any(SocialPost.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "{\"id\":\"page1_post1\",\"message\":\"Laser promo\",\"created_time\":\"2026-12-22T01:00:00+0000\","
                + "\"permalink_url\":\"https://facebook.com/page1/posts/post1\","
                + "\"full_picture\":\"https://cdn.example/p.jpg\","
                + "\"reactions\":{\"summary\":{\"total_count\":34},\"data\":[]},"
                + "\"comments\":{\"summary\":{\"total_count\":21},\"data\":[]}}";
        assertTrue(service.upsertFeedPost(tenant, mapper.readTree(json)));
        assertEquals("facebook-feed", stored.get().getSource());
        assertEquals("https://facebook.com/page1/posts/post1", stored.get().getPermalink());
        assertEquals("https://cdn.example/p.jpg", stored.get().getMediaUrl());
        assertEquals(Integer.valueOf(21), stored.get().getCommentCount());
        assertEquals(Integer.valueOf(34), stored.get().getLikeCount());
    }

    @Test
    void feedPostWithoutReactionsSummaryKeepsLikeCountNullAndHistoryPreserved() throws Exception {
        SocialPost existing = new SocialPost();
        existing.setTenantId(7L);
        existing.setExternalPostId("page1_post1");
        existing.setCaption("Laser promo");
        existing.setLikeCount(Integer.valueOf(34));
        existing.setCommentCount(Integer.valueOf(21));
        when(posts.findByTenantIdAndExternalPostId(eq(7L), eq("page1_post1")))
                .thenReturn(Optional.of(existing));
        String json = "{\"id\":\"page1_post1\",\"message\":\"Laser promo\","
                + "\"created_time\":\"2026-12-22T01:00:00+0000\"}";
        assertFalse(service.upsertFeedPost(tenant, mapper.readTree(json)));
        assertEquals(Integer.valueOf(34), existing.getLikeCount());
        assertEquals(Integer.valueOf(21), existing.getCommentCount());
    }

    @Test
    void feedPostLongSignedImageUrlNotTruncatedAndAttachmentPreferred() throws Exception {
        AtomicReference<SocialPost> stored = new AtomicReference<SocialPost>();
        when(posts.save(any(SocialPost.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        StringBuilder sig = new StringBuilder();
        for (int i = 0; i < 600; i++) sig.append("a");
        String longUrl = "https://scontent.fkul1-1.fna.fbcdn.net/v/t39/photo.jpg?oh=" + sig + "&oe=123";
        String json = "{\"id\":\"page1_post2\",\"message\":\"Hair\","
                + "\"created_time\":\"2026-12-22T01:00:00+0000\","
                + "\"full_picture\":\"https://cdn.example/small.jpg\","
                + "\"attachments\":{\"data\":[{\"type\":\"photo\",\"media\":{\"image\":{\"src\":\""
                + longUrl + "\"}}}]},\"comments\":{\"summary\":{\"total_count\":0},\"data\":[]}}";
        assertTrue(service.upsertFeedPost(tenant, mapper.readTree(json)));
        assertEquals(longUrl, stored.get().getMediaUrl());
        assertTrue(stored.get().getMediaUrl().length() > 512);
    }

    @Test
    void stickerCommentStoresImageUrlAndLegacyLabelNeedsBackfill() throws Exception {
        AtomicReference<SocialComment> stored = new AtomicReference<SocialComment>();
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String img = "https://scontent.fkul1-1.fna.fbcdn.net/sticker.png?oh=abc";
        String json = "{\"id\":\"cstk\",\"from\":{\"id\":\"u1\",\"name\":\"Cristal\"},\"message\":\"\","
                + "\"created_time\":\"2026-12-22T01:00:00+0000\","
                + "\"attachment\":{\"type\":\"sticker\",\"url\":\"https://facebook.com/sticker\","
                + "\"media\":{\"image\":{\"src\":\"" + img + "\"}}}}";
        assertTrue(service.upsertComment(tenant, "page1", "p1", mapper.readTree(json)));
        assertEquals("[Sticker]", stored.get().getMessage());
        assertEquals(img, stored.get().getAttachmentUrl());
        assertEquals("sticker", stored.get().getAttachmentType());
        assertEquals(img, SocialCommentService.toMap(stored.get()).get("attachmentUrl"));

        SocialComment legacy = new SocialComment();
        legacy.setAuthorName("Facebook user");
        legacy.setMessage("[Sticker]");
        assertTrue(SocialCommentService.needsBackfill(legacy));
        legacy.setAttachmentUrl(img);
        assertFalse(SocialCommentService.needsBackfill(legacy));
    }

    @Test
    void commentAlreadyAnsweredByPageIsNotPending() throws Exception {
        AtomicReference<SocialComment> stored = new AtomicReference<SocialComment>();
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "{\"id\":\"c1\",\"from\":{\"id\":\"u1\",\"name\":\"Cristal\"},\"message\":\"Pm\","
                + "\"created_time\":\"2026-12-22T01:00:00+0000\","
                + "\"comments\":{\"data\":[{\"id\":\"r1\",\"from\":{\"id\":\"page1\",\"name\":\"Nuvo\"},"
                + "\"message\":\"DM sent\",\"created_time\":\"2026-12-22T02:00:00+0000\"}]}}";
        assertFalse(service.upsertComment(tenant, "page1", "page1_post1", mapper.readTree(json)));
        assertEquals(SocialCommentStatus.REPLIED, stored.get().getReplyStatus());
        assertEquals("DM sent", stored.get().getReplyText());
    }

    @Test
    void pendingCommentsListFirstOwnExcludedFromPending() {
        SocialComment replied = row(1L, SocialCommentStatus.REPLIED, false, "2026-12-22T05:00:00Z");
        SocialComment pendingOld = row(2L, SocialCommentStatus.PENDING, false, "2026-12-20T05:00:00Z");
        SocialComment own = row(3L, SocialCommentStatus.SKIPPED, true, "2026-12-22T06:00:00Z");
        SocialComment pendingNew = row(4L, SocialCommentStatus.PENDING, false, "2026-12-22T04:00:00Z");
        List<SocialComment> rows = new ArrayList<SocialComment>(
                Arrays.asList(replied, pendingOld, own, pendingNew));
        when(comments.findByTenantIdOrderByCommentedAtDesc(eq(7L), any(Pageable.class)))
                .thenReturn(rows);
        List<Map<String, Object>> out = service.listComments(tenant, 50);
        assertEquals(Long.valueOf(4L), out.get(0).get("id"));
        assertEquals(Long.valueOf(2L), out.get(1).get("id"));
        assertEquals(Long.valueOf(1L), out.get(2).get("id"));
        assertEquals(Long.valueOf(3L), out.get(3).get("id"));
    }

    @Test
    void attachmentOnlyCommentGetsLabelAndAuthor() throws Exception {
        AtomicReference<SocialComment> stored = new AtomicReference<SocialComment>();
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "{\"id\":\"c9\",\"from\":{\"id\":\"u9\",\"name\":\"Chow\"},\"message\":\"\","
                + "\"created_time\":\"2026-12-10T02:48:00+0000\","
                + "\"attachment\":{\"type\":\"photo\",\"url\":\"https://example/p\"}}";
        assertTrue(service.upsertComment(tenant, "page1", "page1_post1", mapper.readTree(json)));
        assertEquals("Chow", stored.get().getAuthorName());
        assertEquals("[Photo attachment]", stored.get().getMessage());
        assertEquals(SocialCommentStatus.PENDING, stored.get().getReplyStatus());
    }

    @Test
    void trulyEmptyCommentNotCreatedAndLegacyBlankRetired() throws Exception {
        String json = "{\"id\":\"c10\",\"created_time\":\"2026-11-19T13:08:00+0000\"}";
        assertFalse(service.upsertComment(tenant, "page1", "p1", mapper.readTree(json)));

        SocialComment legacy = row(10L, SocialCommentStatus.PENDING, false, "2026-11-19T13:08:00Z");
        legacy.setExternalCommentId("c10");
        legacy.setAuthorName("");
        legacy.setMessage("");
        when(comments.findByExternalCommentId("c10")).thenReturn(Optional.of(legacy));
        assertFalse(service.upsertComment(tenant, "page1", "p1", mapper.readTree(json)));
        assertEquals(SocialCommentStatus.SKIPPED, legacy.getReplyStatus());
    }

    @Test
    void refreshBackfillsLegacyBlankAndBlankGraphDoesNotWipe() throws Exception {
        SocialComment legacy = row(11L, SocialCommentStatus.PENDING, false, "2026-12-04T14:17:00Z");
        legacy.setExternalCommentId("c11");
        legacy.setAuthorName("");
        legacy.setMessage("");
        when(comments.findByExternalCommentId("c11")).thenReturn(Optional.of(legacy));
        String json = "{\"id\":\"c11\",\"from\":{\"id\":\"u11\",\"name\":\"Neelima\"},"
                + "\"message\":\"Pm price\",\"created_time\":\"2026-12-04T14:17:00+0000\"}";
        assertFalse(service.upsertComment(tenant, "page1", "p1", mapper.readTree(json)));
        assertEquals("Neelima", legacy.getAuthorName());
        assertEquals("Pm price", legacy.getMessage());

        String blank = "{\"id\":\"c11\",\"from\":{},\"message\":\"\"}";
        assertFalse(service.upsertComment(tenant, "page1", "p1", mapper.readTree(blank)));
        assertEquals("Neelima", legacy.getAuthorName());
        assertEquals("Pm price", legacy.getMessage());
        assertEquals(SocialCommentStatus.PENDING, legacy.getReplyStatus());
    }

    @Test
    void listHidesTrulyEmptyAndAuthorFallback() {
        SocialComment empty = row(12L, SocialCommentStatus.PENDING, false, "2026-12-10T02:48:00Z");
        empty.setAuthorName("");
        empty.setMessage("");
        SocialComment noAuthor = row(13L, SocialCommentStatus.PENDING, false, "2026-12-11T02:48:00Z");
        noAuthor.setAuthorName("");
        noAuthor.setMessage("Location?");
        when(comments.findByTenantIdOrderByCommentedAtDesc(eq(7L), any(Pageable.class)))
                .thenReturn(new ArrayList<SocialComment>(Arrays.asList(empty, noAuthor)));
        List<Map<String, Object>> out = service.listComments(tenant, 50);
        assertEquals(1, out.size());
        assertEquals("Facebook user", out.get(0).get("authorName"));
    }

    @Test
    void commentsForPostShowsThreadWithReplyAndPendingCount() {
        SocialPost post = new SocialPost();
        post.setId(99L);
        post.setTenantId(7L);
        post.setPlatform(SocialPlatform.FACEBOOK);
        post.setExternalPostId("page1_post1");
        when(posts.findById(99L)).thenReturn(Optional.of(post));
        SocialComment replied = row(21L, SocialCommentStatus.REPLIED, false, "2026-12-09T06:00:00Z");
        replied.setExternalPostId("page1_post1");
        replied.setMessage("Price?");
        replied.setReplyText("PM sent, thank you!");
        replied.setRepliedAt(Instant.parse("2026-12-09T07:00:00Z"));
        SocialComment pending = row(22L, SocialCommentStatus.PENDING, false, "2026-12-09T08:00:00Z");
        pending.setExternalPostId("page1_post1");
        pending.setAuthorName("");
        // Duplicate of the replied row (same external id) must not double-show.
        SocialComment duplicate = row(23L, SocialCommentStatus.REPLIED, false, "2026-12-09T06:00:00Z");
        duplicate.setExternalCommentId(replied.getExternalCommentId());
        duplicate.setExternalPostId("page1_post1");
        when(comments.findForPost(eq(7L), eq(SocialPlatform.FACEBOOK), eq("page1_post1"),
                any(Pageable.class)))
                .thenReturn(new ArrayList<SocialComment>(Arrays.asList(pending, replied, duplicate)));
        Map<String, Object> out = service.commentsForPost(tenant, 99L);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> thread = (List<Map<String, Object>>) out.get("comments");
        assertEquals(2, thread.size());
        assertEquals(Long.valueOf(21L), thread.get(0).get("id"));
        assertEquals("PM sent, thank you!", thread.get(0).get("replyText"));
        assertEquals("REPLIED", thread.get(0).get("replyStatus"));
        assertEquals(Long.valueOf(22L), thread.get(1).get("id"));
        assertEquals("Facebook user", thread.get(1).get("authorName"));
        assertEquals(Long.valueOf(1L), out.get("pending"));
    }

    @Test
    void commentsForPostEmptyWhenNoExternalIdOrNoComments() {
        SocialPost draft = new SocialPost();
        draft.setId(100L);
        draft.setTenantId(7L);
        draft.setPlatform(SocialPlatform.FACEBOOK);
        when(posts.findById(100L)).thenReturn(Optional.of(draft));
        Map<String, Object> out = service.commentsForPost(tenant, 100L);
        assertEquals(Integer.valueOf(0), out.get("total"));

        SocialPost posted = new SocialPost();
        posted.setId(101L);
        posted.setTenantId(7L);
        posted.setPlatform(SocialPlatform.FACEBOOK);
        posted.setExternalPostId("page1_post9");
        when(posts.findById(101L)).thenReturn(Optional.of(posted));
        when(comments.findForPost(eq(7L), eq(SocialPlatform.FACEBOOK), eq("page1_post9"),
                any(Pageable.class)))
                .thenReturn(new ArrayList<SocialComment>());
        assertEquals(Integer.valueOf(0), service.commentsForPost(tenant, 101L).get("total"));
    }

    @Test
    void commentsForPostRejectsOtherTenantPost() {
        SocialPost other = new SocialPost();
        other.setId(102L);
        other.setTenantId(8L);
        other.setPlatform(SocialPlatform.FACEBOOK);
        other.setExternalPostId("page1_post1");
        when(posts.findById(102L)).thenReturn(Optional.of(other));
        assertThrows(IllegalArgumentException.class, () -> service.commentsForPost(tenant, 102L));
    }

@Test
    void instagramLikersHonestlyUnavailableOnlyCount() {
        SocialPost post = new SocialPost();
        post.setId(201L);
        post.setTenantId(7L);
        post.setPlatform(SocialPlatform.INSTAGRAM);
        post.setExternalPostId("18460508875192198");
        post.setLikeCount(Integer.valueOf(47));
        when(posts.findById(201L)).thenReturn(Optional.of(post));
        Map<String, Object> out = service.likersForPost(tenant, 201L);
        assertEquals(Boolean.FALSE, out.get("available"));
        assertEquals("instagram-api-no-likers", out.get("reason"));
        assertTrue(String.valueOf(out.get("message")).contains("only the like count"));
        assertEquals(Long.valueOf(47L), out.get("total"));
        assertEquals(0, ((List<?>) out.get("likers")).size());
    }

    @Test
    void facebookLikersFromReactionsDedupedWithAvatarAndTotal() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        com.clinicbot.domain.CompanyChannel channel = new com.clinicbot.domain.CompanyChannel();
        channel.setTenantId(7L);
        channel.setPlatform("facebook");
        channel.setPageId("page1");
        channel.setPageAccessToken("page-token");
        when(channels.findByTenantIdAndPlatform(eq(7L), eq("facebook")))
                .thenReturn(Optional.of(channel));
        RestTemplate fakeGraph = new RestTemplate();
        fakeGraph.getInterceptors().add((request, body, execution) -> {
            String json = "{\"data\":["
                    + "{\"id\":\"u1\",\"name\":\"Cristal\",\"type\":\"LOVE\",\"pic\":\"https://cdn.example/c.jpg\"},"
                    + "{\"id\":\"u1\",\"name\":\"Cristal\",\"type\":\"LOVE\"},"
                    + "{\"id\":\"u2\",\"name\":\"\",\"type\":\"LIKE\"}],"
                    + "\"summary\":{\"total_count\":47},\"paging\":{\"next\":\"https://graph.example/next\"}}";
            org.springframework.mock.http.client.MockClientHttpResponse resp =
                    new org.springframework.mock.http.client.MockClientHttpResponse(
                            json.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            org.springframework.http.HttpStatus.OK);
            resp.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            return resp;
        });
        SocialCommentService svc = new SocialCommentService(comments, posts, channels,
                mock(TenantRepository.class), new MetaProperties(), new AppProperties(),
                mock(RagService.class), mock(TelemetryService.class), fakeGraph);
        SocialPost post = new SocialPost();
        post.setId(202L);
        post.setTenantId(7L);
        post.setPlatform(SocialPlatform.FACEBOOK);
        post.setExternalPostId("page1_post1");
        post.setLikeCount(Integer.valueOf(47));
        when(posts.findById(202L)).thenReturn(Optional.of(post));
        Map<String, Object> out = svc.likersForPost(tenant, 202L);
        assertEquals(Boolean.TRUE, out.get("available"));
        assertEquals(Long.valueOf(47L), out.get("total"));
        assertEquals(Boolean.TRUE, out.get("hasMore"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> likers = (List<Map<String, Object>>) out.get("likers");
        assertEquals(2, likers.size());
        assertEquals("Cristal", likers.get(0).get("name"));
        assertEquals("LOVE", likers.get(0).get("type"));
        assertEquals("https://cdn.example/c.jpg", likers.get(0).get("avatarUrl"));
        assertEquals("Facebook user", likers.get(1).get("name"));
    }

    @Test
    void facebookLikersNotConnectedAndOtherTenant() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        when(channels.findByTenantIdAndPlatform(eq(7L), eq("facebook")))
                .thenReturn(Optional.empty());
        SocialCommentService svc = new SocialCommentService(comments, posts, channels,
                mock(TenantRepository.class), new MetaProperties(), new AppProperties(),
                mock(RagService.class), mock(TelemetryService.class), new RestTemplate());
        SocialPost post = new SocialPost();
        post.setId(203L);
        post.setTenantId(7L);
        post.setPlatform(SocialPlatform.FACEBOOK);
        post.setExternalPostId("page1_post1");
        when(posts.findById(203L)).thenReturn(Optional.of(post));
        Map<String, Object> out = svc.likersForPost(tenant, 203L);
        assertEquals(Boolean.FALSE, out.get("available"));
        assertEquals("facebook-not-connected", out.get("reason"));

        SocialPost other = new SocialPost();
        other.setId(204L);
        other.setTenantId(8L);
        other.setPlatform(SocialPlatform.FACEBOOK);
        other.setExternalPostId("page1_post1");
        when(posts.findById(204L)).thenReturn(Optional.of(other));
        assertThrows(IllegalArgumentException.class, () -> svc.likersForPost(tenant, 204L));
    }

    private SocialComment row(Long id, SocialCommentStatus status, boolean fromPage, String at) {
        SocialComment c = new SocialComment();
        c.setId(id);
        c.setTenantId(7L);
        c.setExternalCommentId("c" + id);
        c.setAuthorName("User " + id);
        c.setMessage("Comment " + id);
        c.setReplyStatus(status);
        c.setFromPage(fromPage);
        c.setCommentedAt(Instant.parse(at));
        return c;
    }

    @Test
    void commentAuthorNameAndAvatarStoredAndProfileLookupApplies() throws Exception {
        AtomicReference<SocialComment> stored = new AtomicReference<SocialComment>();
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        String json = "{\"id\":\"c9\",\"from\":{\"id\":\"u9\",\"name\":\"Cristal\","
                + "\"picture\":{\"data\":{\"url\":\"https://cdn.example/a.jpg\"}}},"
                + "\"message\":\"Pm\",\"created_time\":\"2026-12-22T01:00:00+0000\"}";
        assertTrue(service.upsertComment(tenant, "page1", "post1", mapper.readTree(json)));
        assertEquals("Cristal", stored.get().getAuthorName());
        assertEquals("https://cdn.example/a.jpg", stored.get().getAuthorAvatarUrl());
        assertEquals("Cristal", SocialCommentService.toMap(stored.get()).get("authorName"));
        assertEquals("https://cdn.example/a.jpg",
                SocialCommentService.toMap(stored.get()).get("authorAvatarUrl"));

        // Legacy row Graph omitted from on: profile lookup fills name+avatar.
        SocialComment legacy = new SocialComment();
        legacy.setAuthorId("u9");
        legacy.setMessage("Pm");
        assertTrue(SocialCommentService.needsBackfill(legacy));
        SocialCommentService.applyAuthorProfile(legacy, mapper.readTree(
                "{\"name\":\"Cristal\",\"picture\":{\"data\":{\"url\":\"https://cdn.example/a.jpg\"}}}"));
        assertEquals("Cristal", legacy.getAuthorName());
        assertEquals("https://cdn.example/a.jpg", legacy.getAuthorAvatarUrl());
        assertFalse(SocialCommentService.needsBackfill(legacy));
    }

    @Test
    void authorDiagnosticNamesExactBlocker() {
        assertEquals("granted", SocialCommentService.authorPermissionState(
                "public_profile,pages_read_user_content,pages_messaging"));
        assertEquals("not-granted", SocialCommentService.authorPermissionState(
                "public_profile,pages_messaging"));
        assertEquals("not-checked", SocialCommentService.authorPermissionState(null));
        assertEquals("not-checked", SocialCommentService.authorPermissionState(""));

        String missing = SocialCommentService.authorDiagnosticReason("not-granted", 4, null);
        assertTrue(missing.contains("pages_read_user_content was not granted"));
        assertTrue(missing.contains("Reconnect Facebook as the Page admin"));

        String granted = SocialCommentService.authorDiagnosticReason("granted", 4, null);
        assertTrue(granted.contains("pages_read_user_content is granted"));
        assertTrue(granted.contains("Advanced Access"));
        assertTrue(granted.contains("Reconnecting will not fix it"));

        assertEquals(null, SocialCommentService.authorDiagnosticReason("granted", 0, null));
        assertFalse(SocialCommentService.sanitizeMetaError(
                "400 https://graph.facebook.com/x?access" + "_token=SECRET123&fields=id")
                .contains("SECRET123"));
    }
}
