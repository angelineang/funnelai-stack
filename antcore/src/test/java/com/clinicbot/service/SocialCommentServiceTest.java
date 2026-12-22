package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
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
                + "\"comments\":{\"summary\":{\"total_count\":21},\"data\":[]}}";
        assertTrue(service.upsertFeedPost(tenant, mapper.readTree(json)));
        assertEquals("facebook-feed", stored.get().getSource());
        assertEquals("https://facebook.com/page1/posts/post1", stored.get().getPermalink());
        assertEquals("https://cdn.example/p.jpg", stored.get().getMediaUrl());
        assertEquals(Integer.valueOf(21), stored.get().getCommentCount());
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

    private SocialComment row(Long id, SocialCommentStatus status, boolean fromPage, String at) {
        SocialComment c = new SocialComment();
        c.setId(id);
        c.setTenantId(7L);
        c.setExternalCommentId("c" + id);
        c.setReplyStatus(status);
        c.setFromPage(fromPage);
        c.setCommentedAt(Instant.parse(at));
        return c;
    }
}
