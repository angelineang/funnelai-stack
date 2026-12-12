package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialCommentRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SocialCommentServiceTest {

    private SocialCommentRepository comments;
    private SocialCommentService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        comments = mock(SocialCommentRepository.class);
        service = new SocialCommentService(
                comments,
                mock(CompanyChannelRepository.class),
                mock(TenantRepository.class),
                new MetaProperties(),
                new AppProperties(),
                mock(RagService.class),
                mock(TelemetryService.class),
                new RestTemplate());
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
    }

    @Test
    void upsertCreatesPendingForVisitorComment() throws Exception {
        when(comments.findByExternalCommentId("c1")).thenReturn(Optional.<SocialComment>empty());
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> inv.getArgument(0));

        ObjectMapper mapper = new ObjectMapper();
        boolean created = service.upsertComment(tenant, "page-9", "post-1", mapper.readTree(
                "{\"id\":\"c1\",\"message\":\"Price?\",\"created_time\":\"2024-06-01T10:00:00+0000\","
                        + "\"from\":{\"id\":\"user-1\",\"name\":\"Alex\"}}"));

        assertTrue(created);
    }

    @Test
    void upsertSkipsPageOwnComment() throws Exception {
        when(comments.findByExternalCommentId("c2")).thenReturn(Optional.<SocialComment>empty());
        when(comments.save(any(SocialComment.class))).thenAnswer(inv -> {
            SocialComment row = inv.getArgument(0);
            assertTrue(row.isFromPage());
            assertEquals(SocialCommentStatus.SKIPPED, row.getReplyStatus());
            return row;
        });

        ObjectMapper mapper = new ObjectMapper();
        boolean created = service.upsertComment(tenant, "page-9", "post-1", mapper.readTree(
                "{\"id\":\"c2\",\"message\":\"Thanks\",\"created_time\":\"2024-06-01T10:00:00+0000\","
                        + "\"from\":{\"id\":\"page-9\",\"name\":\"Clinic\"}}"));

        assertFalse(created);
    }

    @Test
    void statusNotConnectedWhenNoPage() {
        assertEquals("not-connected", service.statusFor(tenant).get("autoReply"));
    }

    @Test
    void feedCommentsUriIsSingleEncoded() {
        URI uri = SocialCommentService.feedCommentsUri(
                "https://graph.facebook.com/v21.0", "page-9", "token");
        String raw = uri.toString();
        assertTrue(raw.contains("%7B") || raw.contains("{"), raw);
        assertFalse(raw.contains("%257B"), raw);
        assertFalse(raw.contains("%257D"), raw);
    }
}
