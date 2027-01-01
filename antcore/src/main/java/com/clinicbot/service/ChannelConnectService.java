package com.clinicbot.service;

import com.clinicbot.config.ChannelProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Each company signs in to its own business account.
 * App ids live in the server env. The business token stays on that company.
 */
@Service
public class ChannelConnectService {

    private static final Logger log = LoggerFactory.getLogger(ChannelConnectService.class);
    // 60 minutes: Meta 2FA / checkpoint / account-switch screens routinely take
    // longer than 10 minutes; a short TTL made the callback land on
    // "session expired" after a successful 2FA with no way back.
    private static final long STATE_MS = 60L * 60L * 1000L;
    private static final String YOUTUBE_SCOPE = "https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.readonly";
    private static final String BUSINESS_SCOPE = "https://www.googleapis.com/auth/business.manage";

    private final ChannelProperties properties;
    private final CompanyChannelRepository channels;
    private final TenantRepository tenants;
    private final ObjectMapper objectMapper;
    private final TelegramInboundService telegramInboundService;
    private FacebookLeadSyncService facebookLeadSyncService;

    @Autowired(required = false)
    public void setFacebookLeadSyncService(FacebookLeadSyncService facebookLeadSyncService) {
        this.facebookLeadSyncService = facebookLeadSyncService;
    }

    private InstagramSyncService instagramSyncService;

    private SocialInsightsService socialInsightsService;

    @Autowired(required = false)
    public void setSocialInsightsService(SocialInsightsService socialInsightsService) {
        this.socialInsightsService = socialInsightsService;
    }

    @Autowired(required = false)
    public void setInstagramSyncService(InstagramSyncService instagramSyncService) {
        this.instagramSyncService = instagramSyncService;
    }
    private final RestTemplate http;
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<String, Pending>();
    /** Multi-Page Meta logins waiting for the owner to pick a Page. Tokens stay server-side, 10 min TTL. */
    final ConcurrentHashMap<String, Selection> selections = new ConcurrentHashMap<String, Selection>();
    /** Post-connect Meta sync (subscribe/scopes/insights/leads) runs here,
     *  never inside the select-page HTTP request: the full pull is dozens
     *  of sequential Graph calls and blew the 60s proxy timeout (504)
     *  even though the Page choice itself is one DB save. */
    ExecutorService connectSyncExecutor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "channel-connect-sync");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<String> connectSyncing = ConcurrentHashMap.newKeySet();

    public ChannelConnectService(ChannelProperties properties,
                                 CompanyChannelRepository channels,
                                 TenantRepository tenants,
                                 ObjectMapper objectMapper) {
        this(properties, channels, tenants, objectMapper, null);
    }

    @Autowired
    public ChannelConnectService(ChannelProperties properties,
                                 CompanyChannelRepository channels,
                                 TenantRepository tenants,
                                 ObjectMapper objectMapper,
                                 TelegramInboundService telegramInboundService) {
        this.properties = properties;
        this.channels = channels;
        this.tenants = tenants;
        this.objectMapper = objectMapper;
        this.telegramInboundService = telegramInboundService;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(8000);
        this.http = new RestTemplate(factory);
    }

    public Map<String, Object> start(Tenant tenant, String platform) {
        String kind = normalize(platform);
        requireApp(kind);
        String state = UUID.randomUUID().toString().replace("-", "");
        String verifier = "x".equals(kind) ? codeVerifier() : "";
        pending.put(state, new Pending(tenant.getCode(), kind, System.currentTimeMillis(), verifier));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("url", authorizeUrl(kind, state, verifier));
        if ("facebook".equals(kind) || "instagram".equals(kind) || "facebook-groups".equals(kind)) {
            // Portal shows pre-connect guidance: Meta authorizes a personal profile
            // that admins the Page/business, never the Page profile itself. Browsing
            // Facebook as the Page makes Meta force a switch to that personal profile.
            out.put("flow", blank(configIdFor(kind)) ? "facebook-login" : "facebook-login-for-business");
            out.put("guidance", "personal-profile-admin");
        }
        return out;
    }

    /**
     * Google sends YouTube and Google Business back to the one redirect already
     * registered on the Google client. The pending state says which channel it was.
     */
    @Transactional
    public String finishFromState(String code, String state) {
        Pending row = pending.get(state == null ? "" : state);
        if (row == null) {
            return portalRedirect("google", "failed");
        }
        return finish(row.platform, code, state);
    }

    /** Browser redirect when Meta returns error= instead of code=. */
    public String finishDenied(String platform, String error, String reason) {
        String kind;
        try {
            kind = normalize(platform);
        } catch (RuntimeException ex) {
            kind = "unknown";
        }
        String detail = blank(reason) ? (blank(error) ? "denied" : error.trim()) : reason.trim();
        if ("access_denied".equalsIgnoreCase(detail) || "user_cancelled".equalsIgnoreCase(detail)
                || detail.toLowerCase().contains("cancel")) {
            detail = "Connect cancelled. No account was connected.";
        } else if (detail.toLowerCase().contains("feature unavailable")
                || detail.toLowerCase().contains("updating additional details")
                || detail.toLowerCase().contains("app not active")
                || detail.toLowerCase().contains("not available for this app")) {
            detail = "Meta blocked Facebook Login for this app (Feature unavailable). "
                    + "In developers.facebook.com open the app: 1) App Review > Permissions and Features "
                    + "- request Advanced Access for public_profile; 2) add the personal profile you "
                    + "log in with under App Roles (Admin/Developer/Tester) for immediate testing; "
                    + "3) complete App Settings > Basic (privacy policy URL, data deletion, category, icon) "
                    + "and clear Required Actions; 4) switch the app to Live. Then click Connect again.";
        } else if (detail.toLowerCase().contains("checkpoint")
                || detail.toLowerCase().contains("two-factor")
                || detail.toLowerCase().contains("two factor")
                || detail.toLowerCase().contains("confirm your identity")
                || detail.toLowerCase().contains("security check")) {
            detail = "Meta stopped at a 2FA / identity checkpoint and did not return to AntcoreAI. "
                    + "Finish the checkpoint in facebook.com first (same personal admin profile), then click Connect again "
                    + "and complete 2FA in the same window without closing it. "
                    + "If Facebook Page is already connected, use Enable Instagram from Facebook Page in Social Publisher instead — no second login needed.";
        } else if (detail.toLowerCase().contains("redirect_uri")
                || detail.toLowerCase().contains("redirect uri")
                || detail.toLowerCase().contains("url blocked")
                || detail.toLowerCase().contains("domain of this url")) {
            detail = "Meta rejected the callback URL. In developers.facebook.com > Facebook Login > Settings, "
                    + "add this exact Valid OAuth Redirect URI: " + redirect(kind)
                    + " — then click Connect again. (" + detail + ")";
        } else if (detail.toLowerCase().contains("invalid scopes")
                || detail.toLowerCase().contains("invalid scope")) {
            detail = "Meta rejected a requested permission (Invalid Scopes). In developers.facebook.com "
                    + "enable the Pages/Messenger/Instagram use cases and permissions for this app, "
                    + "or create a Facebook Login for Business configuration and set its ID on the server. "
                    + "Then click Connect again. (" + detail + ")";
        }
        log.warn("Channel connect denied platform={} error={}", kind, sanitize(detail));
        return portalRedirect(kind, "failed", detail);
    }

    /** Browser redirect from the business login. Returns the portal URL to open next. */
    @Transactional
    public String finish(String platform, String code, String state) {
        String kind;
        try {
            kind = normalize(platform);
        } catch (RuntimeException ex) {
            return portalRedirect("unknown", "failed", "unknown channel");
        }
        Pending row = pending.remove(state == null ? "" : state);
        if (row == null || !kind.equals(row.platform) || System.currentTimeMillis() - row.created > STATE_MS) {
            log.warn("Channel connect state missing or expired platform={}", kind);
            return portalRedirect(kind, "failed",
                    "Connect session expired or the server restarted during Meta login (2FA can take a while). "
                            + "Nothing was connected. Click Connect again and finish 2FA in the same window without closing it"
                            + ("instagram".equals(kind)
                                    ? ", or use Enable Instagram from Facebook Page in Social Publisher if Facebook is already connected."
                                    : "."));
        }
        String granted = code == null ? "" : code.trim();
        if (granted.endsWith("#_")) {
            granted = granted.substring(0, granted.length() - 2);
        }
        if (granted.isEmpty()) {
            return portalRedirect(kind, "failed", "no authorization code");
        }
        Tenant tenant = tenants.findByCode(row.tenantCode).orElse(null);
        if (tenant == null) {
            return portalRedirect(kind, "failed", "company not found");
        }
        try {
            if ("facebook".equals(kind) || "instagram".equals(kind)) {
                String meta = finishMeta(tenant, kind, granted);
                if (meta != null) {
                    return meta;
                }
            }
            CompanyChannel saved = channels.findByTenantIdAndPlatform(tenant.getId(), kind).orElse(new CompanyChannel());
            saved.setTenantId(tenant.getId());
            saved.setPlatform(kind);
            fillAccount(saved, granted, row.verifier);
            if (blank(saved.getAccessToken()) || blank(saved.getAccountName())) {
                log.warn("Channel connect incomplete platform={} tenant={}", kind, tenant.getCode());
                return portalRedirect(kind, "failed", "no Page or ad account returned");
            }
            saved.setInsightsStatus("syncing");
            saved.setInsightsError(null);
            saved.setGrantedScopes(null);
            saved.setSyncedAt(Instant.now());
            channels.save(saved);
            scheduleConnectSync(tenant.getId(), kind, saved.getAccountId(),
                    saved.getAccessToken(), saved.getPageId(), saved.getPageAccessToken(), false);
            return portalRedirect(kind, "connected");
        } catch (RuntimeException ex) {
            log.warn("Channel connect failed platform={} tenant={}: {}", kind, tenant.getCode(), sanitize(ex.getMessage()));
            return portalRedirect(kind, "failed", ex.getMessage());
        }
    }

    /**
     * Stores this company's WhatsApp phone number ID.
     * Another company's row is left as it is.
     */
    @Transactional
    public Map<String, Object> connectWhatsapp(Tenant tenant, String phoneNumberId) {
        String id = phoneNumberId == null ? "" : phoneNumberId.trim();
        if (!id.matches("[0-9]{8,32}")) {
            throw new IllegalArgumentException("Enter the WhatsApp phone number ID from Meta.");
        }
        Tenant other = tenants.findByMetaPhoneNumberId(id).orElse(null);
        if (other != null && other.getId() != null && tenant.getId() != null && !other.getId().equals(tenant.getId())) {
            throw new IllegalArgumentException("That phone number ID belongs to another company.");
        }
        tenant.setMetaPhoneNumberId(id);
        tenant.setWhatsappLastSyncAt(Instant.now());
        tenants.save(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("platform", "whatsapp");
        out.put("connected", Boolean.TRUE);
        out.put("accountName", id);
        return out;
    }

    /** Checks the bot, points its webhook at this company, then stores the token. */
    @Transactional
    public Map<String, Object> connectTelegram(Tenant tenant, String botToken) {
        String token = botToken == null ? "" : botToken.trim();
        if (!token.matches("[0-9]{5,20}:[A-Za-z0-9_-]{30,}")) {
            throw new IllegalArgumentException("Enter the Telegram bot token from BotFather.");
        }
        JsonNode me;
        try {
            me = get("https://api.telegram.org/bot" + token + "/getMe");
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Telegram did not accept that bot token.");
        }
        if (!me.path("ok").asBoolean(false)) {
            throw new IllegalArgumentException("Telegram did not accept that bot token.");
        }
        JsonNode result = me.path("result");
        String id = text(result, "id");
        String username = text(result, "username");
        String name = text(result, "first_name");
        if (id.isEmpty() || (username.isEmpty() && name.isEmpty())) {
            throw new IllegalArgumentException("Telegram did not return a bot account.");
        }
        CompanyChannel saved = channels.findByTenantIdAndPlatform(tenant.getId(), "telegram").orElse(new CompanyChannel());
        saved.setTenantId(tenant.getId());
        saved.setPlatform("telegram");
        saved.setAccessToken(token);
        saved.setAccountId(id);
        saved.setAccountName(username.isEmpty() ? name : "@" + username);
        saved.setSyncedAt(Instant.now());
        if (telegramInboundService != null) {
            telegramInboundService.registerWebhook(token, base() + "/webhooks/telegram/" + tenant.getCode());
        }
        channels.save(saved);
        return savedView(saved);
    }

    /**
     * Removes this company's saved login(s). The business account itself is
     * left in place, and historical synced data (posts, sessions, leads) is
     * RETAINED: only tokens/scopes/status clear, the channel row stays with
     * its last-synced time so counts can be labelled historical, never
     * zeroed. Facebook and Instagram move together (Angeline 2026-12-30):
     * disconnecting Facebook also disconnects Instagram, even if Instagram
     * was connected standalone.
     */
    @Transactional
    public Map<String, Object> disconnect(Tenant tenant, String platform) {
        String kind = platform == null ? "" : platform.trim().toLowerCase();
        if ("whatsapp".equals(kind)) {
            tenant.setMetaPhoneNumberId(null);
            tenants.save(tenant);
            return disconnected(kind);
        }
        if (!"telegram".equals(kind)) {
            kind = normalize(kind);
        }
        List<String> kinds = new ArrayList<String>();
        kinds.add(kind);
        if ("facebook".equals(kind)) {
            kinds.add("instagram");
        }
        for (String each : kinds) {
            CompanyChannel row = channels.findByTenantIdAndPlatform(tenant.getId(), each).orElse(null);
            if (row != null) {
                if ("telegram".equals(each) && telegramInboundService != null) {
                    telegramInboundService.removeWebhook(row.getAccessToken());
                }
                clearLogin(row, "facebook".equals(kind) && "instagram".equals(each)
                        ? "Disconnected together with Facebook. Historical posts, sessions and leads are kept."
                        : "Disconnected. Historical posts, sessions and leads are kept.");
                channels.save(row);
            }
        }
        Map<String, Object> out = disconnected(kind);
        out.put("disconnectedPlatforms", kinds);
        out.put("historicalDataRetained", Boolean.TRUE);
        if ("facebook".equals(kind)) {
            out.put("instagramConnected", Boolean.FALSE);
        }
        return out;
    }

    /** Clear login only; account identity + syncedAt stay for historical labelling. */
    static void clearLogin(CompanyChannel row, String note) {
        row.setAccessToken(null);
        row.setPageAccessToken(null);
        row.setGrantedScopes(null);
        row.setInsightsStatus(null);
        row.setInsightsError(null);
        row.setConnectionNote(note);
    }

    /** Exact reason Instagram did not connect together with Facebook. */
    static String instagramNotConnectedNote(String pageName, String grantedScopes, boolean loginForBusiness) {
        String page = pageName == null || pageName.trim().isEmpty() ? "the connected Facebook Page" : pageName.trim();
        boolean scopesChecked = grantedScopes != null && !grantedScopes.trim().isEmpty();
        if (scopesChecked && !scopeGranted(grantedScopes, "instagram_basic")) {
            return "Facebook connected, Instagram not connected: instagram_basic was not granted"
                    + (loginForBusiness
                            ? " — add instagram_basic, instagram_manage_comments and instagram_manage_messages to the Meta Login for Business configuration, then reconnect Facebook."
                            : " — reconnect Facebook as the Page admin and grant instagram_basic, instagram_manage_comments and instagram_manage_messages.");
        }
        return "Facebook connected, Instagram not connected: no Instagram professional account is linked to \"" + page
                + "\". Link it in Meta Business Suite (Settings > Instagram accounts) or Page Settings > Linked accounts, then reconnect Facebook — Instagram connects together automatically.";
    }

    @Transactional
    public List<CompanyChannel> fresh(Long tenantId) {
        List<CompanyChannel> rows = channels.findByTenantId(tenantId);
        for (CompanyChannel row : rows) {
            if (!row.hasLogin()) {
                // Disconnected: keep historical counts + last-synced time as-is.
                continue;
            }
            // Error rows retry after 5 minutes (a reconnect or a Meta-console
            // permission fix must show up without waiting); ok rows every 6 hours
            // (full FB/IG insights pull is ~10 Graph calls per channel).
            long retryAfter = "error".equals(row.getInsightsStatus()) ? 300L : 21600L;
            if (row.getInsightsStatus() == null || row.getSyncedAt() == null || row.getSyncedAt().isBefore(Instant.now().minusSeconds(retryAfter))) {
                try {
                    pull(row);
                    channels.save(row);
                } catch (RuntimeException ignored) {
                    // Keep the last saved numbers when the network call fails.
                }
            }
        }
        return rows;
    }


    /** Force an insights pull for every connected channel now (Funnel Builder Refresh button). */
    @Transactional
    public List<CompanyChannel> refreshInsights(Long tenantId) {
        List<CompanyChannel> rows = channels.findByTenantId(tenantId);
        for (CompanyChannel row : rows) {
            if (!row.hasLogin()) {
                continue;
            }
            try {
                pull(row);
                channels.save(row);
            } catch (RuntimeException ignored) {
                // pull() already records the error on the row.
            }
        }
        return rows;
    }

    /**
     * Facebook/Instagram callback. Returns a portal redirect when handled here
     * (connected, or choose-page when the admin manages several Pages), or null
     * to fall through to the legacy single-account path (Facebook ad account
     * when the login returned no Page at all).
     */
    private String finishMeta(Tenant tenant, String platform, String code) {
        String userToken = facebookToken(code, platform);
        List<PageChoice> pages = metaPages(platform, userToken);
        if (pages.isEmpty()) {
            if ("instagram".equals(platform)) {
                throw new IllegalStateException("No Instagram professional account is linked to a Facebook Page you manage. "
                        + "Sign in with the personal profile that admins the Page, select the business and Page, then try again.");
            }
            return null;
        }
        if (pages.size() > 1) {
            String selectionId = UUID.randomUUID().toString().replace("-", "");
            selections.put(selectionId, new Selection(tenant.getCode(), platform, userToken, pages, System.currentTimeMillis()));
            return base() + "/login?channel=" + enc(platform) + "&result=choose-page&selection=" + enc(selectionId);
        }
        saveMetaPage(tenant, platform, userToken, pages.get(0));
        return portalRedirect(platform, "connected");
    }

    /** Pages the signed-in personal profile admins. Instagram: only Pages with a linked IG professional account. */
    private List<PageChoice> metaPages(String platform, String userToken) {
        // Facebook too: a Page with a linked IG professional account can
        // enable Instagram in the same connect (see saveMetaPage), and the
        // picker can show which Page carries the IG account.
        String fields = "id,name,access_token,instagram_business_account{id,username,name},"
                + "connected_instagram_account{id,username,name}";
        JsonNode data;
        try {
            data = get("https://graph.facebook.com/v21.0/me/accounts?fields=" + enc(fields)
                    + "&access_token=" + enc(userToken)).path("data");
        } catch (RuntimeException ex) {
            log.warn("Meta me/accounts failed platform={}: {}", platform, sanitize(ex.getMessage()));
            return new ArrayList<PageChoice>();
        }
        List<PageChoice> pages = new ArrayList<PageChoice>();
        if (!data.isArray()) {
            return pages;
        }
        for (int i = 0; i < data.size(); i++) {
            JsonNode page = data.get(i);
            String id = text(page, "id");
            if (id.isEmpty()) {
                continue;
            }
            JsonNode ig = linkedInstagram(page);
            String igId = text(ig, "id");
            if ("instagram".equals(platform) && igId.isEmpty()) {
                continue;
            }
            String igName = text(ig, "username");
            if (igName.isEmpty()) {
                igName = text(ig, "name");
            }
            pages.add(new PageChoice(id, text(page, "name"), text(page, "access_token"), igId, igName));
        }
        return pages;
    }

    /** Page choices for the portal picker. Ids and names only — never tokens. */
    public List<Map<String, Object>> pendingPages(Tenant tenant, String platform, String selectionId) {
        Selection selection = requireSelection(tenant, platform, selectionId);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (PageChoice page : selection.pages) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", page.id);
            row.put("name", page.name.isEmpty() ? page.id : page.name);
            if (!page.igName.isEmpty()) {
                row.put("detail", "@" + page.igName.replaceFirst("^@", ""));
            }
            out.add(row);
        }
        return out;
    }

    /** Owner picked a Page from the picker: store it on this tenant only. */
    @Transactional
    public Map<String, Object> selectPage(Tenant tenant, String platform, String selectionId, String pageId) {
        Selection selection = requireSelection(tenant, platform, selectionId);
        PageChoice chosen = null;
        for (PageChoice page : selection.pages) {
            if (page.id.equals(pageId == null ? "" : pageId.trim())) {
                chosen = page;
            }
        }
        if (chosen == null) {
            throw new IllegalArgumentException("That Page was not in the list returned by Meta. Click Connect again.");
        }
        selections.remove(selectionId);
        CompanyChannel saved = saveMetaPage(tenant, selection.platform, selection.userToken, chosen);
        return savedView(saved);
    }

    private Selection requireSelection(Tenant tenant, String platform, String selectionId) {
        String kind = normalize(platform);
        Selection selection = selections.get(selectionId == null ? "" : selectionId);
        if (selection == null || !kind.equals(selection.platform)
                || !tenant.getCode().equals(selection.tenantCode)
                || System.currentTimeMillis() - selection.created > STATE_MS) {
            if (selection != null && System.currentTimeMillis() - selection.created > STATE_MS) {
                selections.remove(selectionId);
            }
            throw new IllegalArgumentException("Page selection expired. Click Connect again.");
        }
        return selection;
    }


    /**
     * Enable Instagram from the already-connected Facebook Page without an
     * Instagram login: Page token first, then the stored Facebook user token's
     * /me/accounts list. Both lookups ask Meta for the Page's linked IG
     * professional account. Failures name the exact stage Meta stopped at.
     */
    @Transactional
    public Map<String, Object> enableInstagramFromFacebook(Tenant tenant) {
        CompanyChannel fb = channels.findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
        if (fb == null || !fb.hasLogin()) {
            throw new IllegalStateException("Facebook Page is not connected for this company. Connect Facebook first, then click Enable Instagram from Facebook Page.");
        }
        String pageId = fb.getPageId() == null || fb.getPageId().trim().isEmpty()
                ? fb.getAccountId() : fb.getPageId().trim();
        String pageToken = fb.getPageAccessToken() == null || fb.getPageAccessToken().trim().isEmpty()
                ? fb.getAccessToken() : fb.getPageAccessToken().trim();
        if (pageId == null || pageId.trim().isEmpty() || pageToken == null || pageToken.trim().isEmpty()) {
            throw new IllegalStateException("Connected Facebook Page has no stored Page ID/token. Reconnect Facebook as the Page admin, then click Enable Instagram from Facebook Page again.");
        }
        pageId = pageId.trim();
        pageToken = pageToken.trim();
        String pageName = fb.getAccountName() == null || fb.getAccountName().trim().isEmpty()
                ? "the connected Facebook Page" : fb.getAccountName().trim();
        String userToken = fb.getAccessToken() == null ? "" : fb.getAccessToken().trim();
        boolean separateUserToken = !userToken.isEmpty() && !userToken.equals(pageToken);
        boolean instagramBasicGranted = scopeGranted(fb.getGrantedScopes(), "instagram_basic");
        boolean scopesChecked = fb.getGrantedScopes() != null && !fb.getGrantedScopes().trim().isEmpty();

        // Route 1 (primary, no user-token dependency): the stored Page token
        // reads its own Page. Meta omits the linked-IG fields silently when
        // the login that minted this Page token never granted
        // instagram_basic — that is a scope problem, not "Page not returned".
        JsonNode ig = null;
        String pageTokenError = "";
        boolean pageTokenReturnedPage = false;
        try {
            JsonNode page = get(linkedInstagramPageUrl(pageId, pageToken));
            pageTokenReturnedPage = !text(page, "id").isEmpty() || !text(page, "name").isEmpty();
            ig = linkedInstagram(page);
            if (!text(page, "name").isEmpty()) {
                pageName = text(page, "name");
            }
        } catch (RuntimeException ex) {
            pageTokenError = graphError(ex);
            log.warn("IG-from-FB Page-token lookup failed tenant={}: {}", tenant.getCode(), pageTokenError);
        }
        String igId = ig == null ? "" : text(ig, "id");
        if (!igId.isEmpty()) {
            return instagramEnabled(tenant, fb, pageId, pageName, pageToken, ig);
        }

        // Route 2: the stored Facebook user token. /me/accounts first (all
        // pages of the paging cursor — the Page may sit beyond page one),
        // then business-portfolio owned/client Pages, which /me/accounts
        // omits for Pages reached only through a portfolio assignment. A
        // fresh Page token from either list is tried directly and heals the
        // stored row, so a stale Page token from an earlier login cannot
        // keep blocking Enable after a reconnect.
        String userTokenError = "";
        boolean pageReturned = false;
        int pagesSeen = 0;
        if (separateUserToken) {
            List<JsonNode> accountPages = new ArrayList<JsonNode>();
            try {
                accountPages = accountPages(userToken);
            } catch (RuntimeException ex) {
                userTokenError = graphError(ex);
                log.warn("IG-from-FB user-token lookup failed tenant={}: {}", tenant.getCode(), userTokenError);
            }
            pagesSeen = accountPages.size();
            JsonNode match = findPage(accountPages, pageId);
            if (match == null && userTokenError.isEmpty()) {
                try {
                    List<JsonNode> portfolioPages = portfolioPages(userToken);
                    pagesSeen += portfolioPages.size();
                    match = findPage(portfolioPages, pageId);
                } catch (RuntimeException ex) {
                    log.warn("IG-from-FB portfolio lookup failed tenant={}: {}",
                            tenant.getCode(), graphError(ex));
                }
            }
            if (match != null) {
                pageReturned = true;
                if (!text(match, "name").isEmpty()) {
                    pageName = text(match, "name");
                }
                JsonNode linked = linkedInstagram(match);
                String freshPageToken = text(match, "access_token");
                if (!freshPageToken.isEmpty() && !freshPageToken.equals(pageToken)) {
                    fb.setPageAccessToken(freshPageToken);
                    channels.save(fb);
                    pageToken = freshPageToken;
                    if (text(linked, "id").isEmpty()) {
                        try {
                            JsonNode page = get(linkedInstagramPageUrl(pageId, freshPageToken));
                            pageTokenReturnedPage = true;
                            pageTokenError = "";
                            linked = linkedInstagram(page);
                        } catch (RuntimeException ex) {
                            pageTokenError = graphError(ex);
                        }
                    }
                }
                if (!text(linked, "id").isEmpty()) {
                    return instagramEnabled(tenant, fb, pageId, pageName, pageToken, linked);
                }
            }
        }
        throw new IllegalStateException(instagramFromFacebookError(pageName, pageReturned,
                pageTokenError, userTokenError,
                instagramFromFacebookDiagnostics(pageTokenReturnedPage, separateUserToken,
                        pagesSeen, scopesChecked, instagramBasicGranted)));
    }

    private Map<String, Object> instagramEnabled(Tenant tenant, CompanyChannel fb, String pageId,
                                                 String pageName, String pageToken, JsonNode ig) {
        PageChoice chosen = new PageChoice(pageId, pageName, pageToken,
                text(ig, "id"), instagramName(ig));
        String userToken = fb.getAccessToken() == null || fb.getAccessToken().trim().isEmpty()
                ? pageToken : fb.getAccessToken().trim();
        CompanyChannel saved = saveMetaPage(tenant, "instagram", userToken, chosen);
        Map<String, Object> out = savedView(saved);
        out.put("instagramEnabledFromFacebook", Boolean.TRUE);
        out.put("instagramSyncStarted", Boolean.TRUE);
        return out;
    }

    /** Every Page in /me/accounts, following the paging cursor (bounded). */
    private List<JsonNode> accountPages(String userToken) {
        List<JsonNode> pages = new ArrayList<JsonNode>();
        String url = linkedInstagramAccountsUrl(userToken);
        for (int hop = 0; hop < 5 && url != null && !url.isEmpty(); hop++) {
            JsonNode root = get(url);
            JsonNode data = accountsData(root);
            for (int i = 0; i < data.size(); i++) {
                pages.add(data.get(i));
            }
            String next = text(root.path("paging"), "next");
            url = next.startsWith("https://graph.facebook.com/") ? next : "";
        }
        return pages;
    }

    /** Pages reached through a business portfolio (owned + client), which /me/accounts can omit. */
    private List<JsonNode> portfolioPages(String userToken) {
        String fields = "id,name,owned_pages{id,name,access_token,"
                + "instagram_business_account{id,username,name},connected_instagram_account{id,username,name}},"
                + "client_pages{id,name,access_token,"
                + "instagram_business_account{id,username,name},connected_instagram_account{id,username,name}}";
        JsonNode root = get("https://graph.facebook.com/v21.0/me/businesses?fields=" + enc(fields)
                + "&access_token=" + enc(userToken));
        List<JsonNode> pages = new ArrayList<JsonNode>();
        JsonNode businesses = accountsData(root);
        for (int i = 0; i < businesses.size(); i++) {
            for (String edge : new String[]{"owned_pages", "client_pages"}) {
                JsonNode data = businesses.get(i).path(edge).path("data");
                if (data.isArray()) {
                    for (int j = 0; j < data.size(); j++) {
                        pages.add(data.get(j));
                    }
                }
            }
        }
        return pages;
    }

    private static JsonNode findPage(List<JsonNode> pages, String pageId) {
        for (JsonNode page : pages) {
            if (pageId.equals(text(page, "id"))) {
                return page;
            }
        }
        return null;
    }

    /** Graph list responses wrap rows in data[]; the root object is never the array. */
    static JsonNode accountsData(JsonNode root) {
        JsonNode data = root == null ? null : root.path("data");
        return data != null && data.isArray() ? data
                : com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
    }

    static boolean scopeGranted(String grantedScopes, String scope) {
        return grantedScopes != null && ("," + grantedScopes.replace(" ", "") + ",")
                .contains("," + scope + ",");
    }

    /** Stage-by-stage facts for the error message. Counts/booleans only — never tokens or ids. */
    static String instagramFromFacebookDiagnostics(boolean pageTokenReturnedPage,
                                                   boolean separateUserToken, int pagesSeen,
                                                   boolean scopesChecked, boolean instagramBasicGranted) {
        return "Diagnostics: Page-token route " + (pageTokenReturnedPage
                ? "read the Page but Meta returned no linked Instagram field"
                : "could not read the Page")
                + "; stored Facebook login " + (separateUserToken
                ? "checked, " + pagesSeen + " Page(s) visible to it"
                : "has no separate user token stored")
                + "; instagram_basic " + (!scopesChecked ? "not checked at connect"
                : instagramBasicGranted ? "granted" : "NOT granted to the stored login") + ".";
    }

    // Graph nested-field braces are illegal raw in a URI query (URI.create
    // throws "Illegal character in query"); URL-encode the whole fields value.
    static String linkedInstagramPageUrl(String pageId, String pageToken) {
        return "https://graph.facebook.com/v21.0/" + enc(pageId) + "?fields="
                + enc("name,instagram_business_account{id,username,name},"
                        + "connected_instagram_account{id,username,name}")
                + "&access_token=" + enc(pageToken);
    }

    static String linkedInstagramAccountsUrl(String userToken) {
        return "https://graph.facebook.com/v21.0/me/accounts?fields="
                + enc("id,name,access_token,instagram_business_account{id,username,name},"
                        + "connected_instagram_account{id,username,name}")
                + "&access_token=" + enc(userToken);
    }

    private static JsonNode linkedInstagram(JsonNode page) {
        if (page == null) {
            return null;
        }
        JsonNode business = page.path("instagram_business_account");
        if (!text(business, "id").isEmpty()) {
            return business;
        }
        JsonNode connected = page.path("connected_instagram_account");
        return text(connected, "id").isEmpty() ? null : connected;
    }

    private static String instagramName(JsonNode ig) {
        String name = text(ig, "username");
        return name.isEmpty() ? text(ig, "name") : name;
    }

    static String instagramFromFacebookError(String pageName, boolean pageReturned,
                                             String pageTokenError, String userTokenError) {
        return instagramFromFacebookError(pageName, pageReturned, pageTokenError, userTokenError, "");
    }

    /** Exact, actionable reason; Graph errors are included, tokens never are. */
    static String instagramFromFacebookError(String pageName, boolean pageReturned,
                                             String pageTokenError, String userTokenError,
                                             String diagnostics) {
        StringBuilder message = new StringBuilder();
        if (pageReturned) {
            message.append("Meta returned Facebook Page \"").append(pageName)
                    .append("\", but it has no linked Instagram professional account ")
                    .append("(instagram_business_account / connected_instagram_account is empty). ")
                    .append("Link the Instagram professional account to this Page in Meta Business Suite ")
                    .append("(Settings > Instagram accounts) or Page Settings > Linked accounts, then click ")
                    .append("Enable Instagram from Facebook Page again. If it is already linked, reconnect ")
                    .append("Facebook as the Page admin and grant instagram_basic + pages_show_list.");
        } else if (diagnostics != null && diagnostics.contains("read the Page but")) {
            // The Page token works and the Page exists; Meta simply omitted
            // the linked-IG fields. That is instagram_basic missing from the
            // login that minted the stored tokens (Facebook connect did not
            // request it before), or no IG professional account is linked.
            // Reconnecting Facebook once now grants it — and a linked IG
            // account then enables itself during that reconnect.
            message.append("Meta read Facebook Page \"").append(pageName)
                    .append("\" with the stored Page token, but returned no linked Instagram account. ")
                    .append("The stored login most likely never granted instagram_basic, or no Instagram ")
                    .append("professional account is linked to this Page. Disconnect and reconnect Facebook ")
                    .append("once as the Page admin (the login now requests instagram_basic; a linked Instagram ")
                    .append("account enables itself during reconnect), then click Enable Instagram from ")
                    .append("Facebook Page again if it is still shown.");
        } else {
            message.append("Meta could not read the linked Instagram account for Facebook Page \"")
                    .append(pageName).append("\". Reconnect Facebook as the Page admin and grant ")
                    .append("instagram_basic + pages_show_list, then click Enable Instagram from Facebook Page again.");
        }
        if (pageTokenError != null && !pageTokenError.isEmpty()) {
            message.append(" Page-token error: ").append(pageTokenError);
        }
        if (userTokenError != null && !userTokenError.isEmpty()) {
            message.append(" Facebook-login error: ").append(userTokenError);
        }
        if (diagnostics != null && !diagnostics.isEmpty()) {
            message.append(" ").append(diagnostics);
        }
        return message.toString();
    }

    private static String graphError(RuntimeException ex) {
        String raw = sanitize(ex == null ? "" : ex.getMessage());
        if (raw.isEmpty()) {
            return "Meta request failed without an error message.";
        }
        return raw.length() > 350 ? raw.substring(0, 350) + "…" : raw;
    }

    /**
     * Save the chosen Page fast (DB only) and return. Everything that talks
     * to Meta — Page subscription, granted-scope check, insights/posts pull,
     * lead/DM sync — runs in the background after commit
     * (scheduleConnectSync), so select-page can never 504 on a slow Graph.
     */
    private CompanyChannel saveMetaPage(Tenant tenant, String platform, String userToken, PageChoice page) {
        CompanyChannel saved = channels.findByTenantIdAndPlatform(tenant.getId(), platform).orElse(new CompanyChannel());
        saved.setTenantId(tenant.getId());
        saved.setPlatform(platform);
        if ("instagram".equals(platform)) {
            String name = page.igName.isEmpty() ? page.name : page.igName;
            saved.setAccessToken(page.pageToken.isEmpty() ? userToken : page.pageToken);
            saved.setAccountId(page.igId);
            saved.setAccountName(name.startsWith("@") ? name : "@" + name);
        } else {
            saved.setAccessToken(userToken);
            saved.setAccountId(page.id);
            saved.setAccountName(page.name.isEmpty() ? "Facebook Page" : page.name);
        }
        saved.setPageId(page.id);
        if (!page.pageToken.isEmpty()) {
            saved.setPageAccessToken(page.pageToken);
        }
        // Reconnect clears the previous insights error; background sync
        // re-checks granted scopes and pulls fresh numbers. syncedAt=now
        // stops Dashboard fresh() from blocking on a sync pull meanwhile.
        saved.setInsightsStatus("syncing");
        saved.setInsightsError(null);
        saved.setConnectionNote(null);
        saved.setGrantedScopes(null);
        saved.setSyncedAt(Instant.now());
        channels.save(saved);
        boolean checkInstagramNote = false;
        if ("facebook".equals(platform)) {
            // Facebook and Instagram connect together (Angeline 2026-12-30):
            // no separate Enable click. A linked IG account replaces any
            // previous IG connection with this Page's IG + fresh token.
            // No linked IG: stale IG login clears now (historical data
            // kept); the exact reason is filled in by background sync once
            // granted scopes are known. Never fail Facebook over Instagram.
            try {
                if (!page.igId.isEmpty()) {
                    saveMetaPage(tenant, "instagram", userToken, page);
                } else {
                    checkInstagramNote = true;
                    CompanyChannel existingIg = channels
                            .findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
                    String note = "Facebook connected. Checking the linked Instagram account in the background.";
                    if (existingIg != null && existingIg.hasLogin()) {
                        clearLogin(existingIg, note);
                        channels.save(existingIg);
                    }
                    saved.setConnectionNote(note);
                    channels.save(saved);
                }
            } catch (RuntimeException ex) {
                log.warn("Connect Instagram together with Facebook failed tenant={}: {}",
                        tenant.getCode(), sanitize(ex.getMessage()));
                saved.setConnectionNote("Facebook connected, Instagram not connected: "
                        + sanitize(ex.getMessage())
                        + " Reconnect Facebook as the Page admin granting instagram_basic, instagram_manage_comments and instagram_manage_messages.");
                channels.save(saved);
            }
        }
        scheduleConnectSync(tenant.getId(), platform, saved.getAccountId(),
                userToken, page.id, page.pageToken, checkInstagramNote);
        return saved;
    }

    /** Queue post-connect sync after the DB transaction commits (background
     *  thread must read the new token, not the pre-reconnect row). Deduped
     *  per tenant+platform so double-clicks/reconnects cannot stack pulls. */
    private void scheduleConnectSync(final Long tenantId, final String platform,
                                     final String accountId, final String userToken,
                                     final String pageId, final String pageToken,
                                     final boolean checkInstagramNote) {
        if (tenantId == null || platform == null) {
            return;
        }
        final String key = tenantId + ":" + platform;
        if (!connectSyncing.add(key)) {
            return;
        }
        final Runnable task = new Runnable() {
            public void run() {
                try {
                    syncAfterConnect(tenantId, platform, accountId, userToken,
                            pageId, pageToken, checkInstagramNote);
                } catch (RuntimeException ex) {
                    log.warn("Post-connect sync failed platform={} tenant={}: {}",
                            platform, tenantId, sanitize(ex.getMessage()));
                } finally {
                    connectSyncing.remove(key);
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                public void afterCommit() {
                    connectSyncExecutor.submit(task);
                }

                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        connectSyncing.remove(key);
                    }
                }
            });
        } else {
            connectSyncExecutor.submit(task);
        }
    }

    /** Background only: subscribe, scope check, insights/posts pull, leads. */
    private void syncAfterConnect(Long tenantId, String platform, String accountId,
                                  String userToken, String pageId, String pageToken,
                                  boolean checkInstagramNote) {
        if (("facebook".equals(platform) || "instagram".equals(platform))
                && pageId != null && !pageId.trim().isEmpty()
                && pageToken != null && !pageToken.trim().isEmpty()) {
            // Page subscription also delivers Instagram DM webhooks for the linked IG account.
            subscribeMessenger(pageId.trim(), pageToken.trim());
        }
        CompanyChannel row = channels.findByTenantIdAndPlatform(tenantId, platform).orElse(null);
        if (row == null || !row.hasLogin()) {
            return;
        }
        if (accountId != null && !accountId.isEmpty()
                && !accountId.equals(row.getAccountId())) {
            return; // a newer reconnect/disconnect replaced this connection
        }
        if ("facebook".equals(platform) || "instagram".equals(platform)) {
            String scopes = grantedScopes(userToken);
            if (!scopes.isEmpty()) {
                row.setGrantedScopes(scopes);
            }
        }
        if (checkInstagramNote) {
            row.setConnectionNote(instagramNotConnectedNote(row.getAccountName(),
                    row.getGrantedScopes(), !blank(configIdFor("facebook"))));
        }
        pull(row);
        channels.save(row);
        if ("facebook".equals(platform) && facebookLeadSyncService != null) {
            facebookLeadSyncService.syncAsync(tenantId);
        }
        if ("instagram".equals(platform) && instagramSyncService != null) {
            instagramSyncService.syncAsync(tenantId);
        }
    }

    private void fillAccount(CompanyChannel row, String code, String verifier) {
        String platform = row.getPlatform();
        if ("facebook".equals(platform)) {
            String token = facebookToken(code, platform);
            JsonNode account = facebookAccount(token);
            row.setAccessToken(token);
            row.setAccountId(text(account, "id"));
            row.setAccountName(text(account, "name"));
            attachFacebookPage(row, token);
            return;
        }
        if ("facebook-groups".equals(platform)) {
            fillFacebookGroups(row, code);
            return;
        }
        if ("instagram".equals(platform)) {
            fillInstagram(row, code);
            return;
        }
        if ("tiktok".equals(platform)) {
            JsonNode token = tiktokToken(code);
            row.setAccessToken(text(token, "access_token"));
            JsonNode ids = token.path("advertiser_ids");
            String advertiser = ids.isArray() && ids.size() > 0 ? ids.get(0).asText("") : "";
            row.setAccountId(advertiser);
            row.setAccountName(advertiser.isEmpty() ? "TikTok Ads" : "TikTok " + advertiser);
            return;
        }
        if ("xhs".equals(platform)) {
            JsonNode token = xhsToken(code);
            row.setAccessToken(text(token, "access_token"));
            row.setAccountId(text(token, "advertiser_id"));
            String name = text(token, "advertiser_name");
            row.setAccountName(name.isEmpty() ? "Xiaohongshu" : name);
            return;
        }
        if ("linkedin".equals(platform)) {
            fillLinkedIn(row, code);
            return;
        }
        if ("x".equals(platform)) {
            fillX(row, code, verifier);
            return;
        }
        if ("youtube-shorts".equals(platform)) {
            fillYouTube(row, code);
            return;
        }
        if ("google-business".equals(platform)) {
            fillGoogleBusiness(row, code);
            return;
        }
        throw new IllegalArgumentException("Unknown channel.");
    }

    private void fillFacebookGroups(CompanyChannel row, String code) {
        String token = facebookToken(code, "facebook-groups");
        JsonNode group = first(get("https://graph.facebook.com/v21.0/me/groups?fields=id,name&access_token=" + enc(token)));
        if (group != null && !text(group, "id").isEmpty()) {
            row.setAccessToken(token);
            row.setAccountId(text(group, "id"));
            String name = text(group, "name");
            row.setAccountName(name.isEmpty() ? "Facebook Group" : name);
            return;
        }
        JsonNode me = get("https://graph.facebook.com/v21.0/me?fields=id,name&access_token=" + enc(token));
        String id = text(me, "id");
        String name = text(me, "name");
        if (id.isEmpty() || name.isEmpty()) {
            throw new IllegalStateException("Facebook Groups did not return an account.");
        }
        row.setAccessToken(token);
        row.setAccountId(id);
        row.setAccountName(name);
    }

    /**
     * Instagram Connect uses Facebook Login: user signs in with Facebook, then we
     * pick the Instagram professional account linked to one of their Pages.
     */
    private void fillInstagram(CompanyChannel row, String code) {
        String userToken = facebookToken(code, "instagram");
        JsonNode pages;
        try {
            pages = get("https://graph.facebook.com/v21.0/me/accounts?fields="
                    + enc("id,name,access_token,instagram_business_account{id,username,name}")
                    + "&access_token=" + enc(userToken));
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Instagram did not return a linked Page.");
        }
        JsonNode data = pages.path("data");
        if (!data.isArray() || data.size() == 0) {
            throw new IllegalStateException("No Facebook Page was returned. Link an Instagram professional account to a Page, then try again.");
        }
        for (int i = 0; i < data.size(); i++) {
            JsonNode page = data.get(i);
            JsonNode ig = page.path("instagram_business_account");
            String igId = text(ig, "id");
            if (igId.isEmpty()) {
                continue;
            }
            String name = text(ig, "username");
            if (name.isEmpty()) {
                name = text(ig, "name");
            }
            if (name.isEmpty()) {
                name = text(page, "name");
            }
            if (name.isEmpty()) {
                name = "Instagram";
            }
            String pageToken = text(page, "access_token");
            row.setAccessToken(pageToken.isEmpty() ? userToken : pageToken);
            row.setAccountId(igId);
            row.setAccountName(name.startsWith("@") ? name : "@" + name);
            String pageId = text(page, "id");
            if (!pageId.isEmpty()) {
                row.setPageId(pageId);
            }
            if (!pageToken.isEmpty()) {
                row.setPageAccessToken(pageToken);
            }
            return;
        }
        throw new IllegalStateException("No Instagram professional account is linked to your Facebook Pages.");
    }

    private void fillLinkedIn(CompanyChannel row, String code) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("grant_type", "authorization_code");
        body.put("code", code);
        body.put("redirect_uri", redirect("linkedin"));
        body.put("client_id", properties.getLinkedinClientId());
        body.put("client_secret", properties.getLinkedinClientSecret());
        JsonNode token = postForm("https://www.linkedin.com/oauth/v2/accessToken", body, null);
        String access = text(token, "access_token");
        if (access.isEmpty()) {
            throw new IllegalStateException("LinkedIn did not return a token.");
        }
        JsonNode profile = getBearer("https://api.linkedin.com/v2/userinfo", access);
        String id = text(profile, "sub");
        String name = linkedinOrgName(access);
        if (name.isEmpty()) {
            name = text(profile, "name");
        }
        if (id.isEmpty() || name.isEmpty()) {
            throw new IllegalStateException("LinkedIn did not return an account.");
        }
        row.setAccessToken(access);
        row.setAccountId(id);
        row.setAccountName(name);
    }

    private String linkedinOrgName(String token) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", "Bearer " + token);
            headers.set("X-Restli-Protocol-Version", "2.0.0");
            headers.set("LinkedIn-Version", "202405");
            ResponseEntity<String> response = http.exchange(
                    "https://api.linkedin.com/rest/organizationAcls?q=roleAssignee&role=ADMINISTRATOR",
                    HttpMethod.GET, new HttpEntity<String>(headers), String.class);
            JsonNode elements = read(response.getBody()).path("elements");
            if (!elements.isArray() || elements.size() == 0) {
                return "";
            }
            JsonNode org = elements.get(0);
            String named = text(org.path("organizationalTarget~"), "localizedName");
            if (!named.isEmpty()) {
                return named;
            }
            return text(org, "organizationalTargetName");
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private void fillX(CompanyChannel row, String code, String verifier) {
        if (blank(verifier)) {
            throw new IllegalStateException("X login expired. Try Connect again.");
        }
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("grant_type", "authorization_code");
        body.put("code", code);
        body.put("redirect_uri", redirect("x"));
        body.put("code_verifier", verifier);
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Basic " + basic(properties.getXClientId(), properties.getXClientSecret()));
        JsonNode token = postForm("https://api.x.com/2/oauth2/token", body, headers);
        String access = text(token, "access_token");
        if (access.isEmpty()) {
            throw new IllegalStateException("X did not return a token.");
        }
        JsonNode user = getBearer("https://api.x.com/2/users/me?user.fields=name,username", access).path("data");
        String id = text(user, "id");
        String username = text(user, "username");
        String name = text(user, "name");
        if (id.isEmpty() || (username.isEmpty() && name.isEmpty())) {
            throw new IllegalStateException("X did not return an account.");
        }
        row.setAccessToken(access);
        row.setAccountId(id);
        row.setAccountName(username.isEmpty() ? name : "@" + username);
    }

    private void fillYouTube(CompanyChannel row, String code) {
        String access = googleToken(code, "youtube-shorts");
        JsonNode items = getBearer("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true", access).path("items");
        if (!items.isArray() || items.size() == 0) {
            throw new IllegalStateException("YouTube did not return a channel.");
        }
        JsonNode channel = items.get(0);
        String id = text(channel, "id");
        String name = text(channel.path("snippet"), "title");
        if (id.isEmpty() || name.isEmpty()) {
            throw new IllegalStateException("YouTube did not return a channel.");
        }
        row.setAccessToken(access);
        row.setAccountId(id);
        row.setAccountName(name);
    }

    private void fillGoogleBusiness(CompanyChannel row, String code) {
        String access = googleToken(code, "google-business");
        JsonNode accounts;
        try {
            accounts = getBearer("https://mybusinessaccountmanagement.googleapis.com/v1/accounts", access).path("accounts");
        } catch (RestClientResponseException ex) {
            throw new IllegalStateException(googleApiMessage(ex.getResponseBodyAsString()));
        }
        if (!accounts.isArray() || accounts.size() == 0) {
            throw new IllegalStateException("Google Business did not return an account.");
        }
        JsonNode account = accounts.get(0);
        String id = text(account, "name");
        String name = text(account, "accountName");
        if (name.isEmpty()) {
            name = id;
        }
        if (id.isEmpty() || name.isEmpty()) {
            throw new IllegalStateException("Google Business did not return an account.");
        }
        row.setAccessToken(access);
        row.setAccountId(id);
        row.setAccountName(name);
    }

    private String googleToken(String code, String platform) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("code", code);
        body.put("client_id", properties.getGoogleClientId());
        body.put("client_secret", properties.getGoogleClientSecret());
        body.put("redirect_uri", googleRedirect());
        body.put("grant_type", "authorization_code");
        String access = text(postForm("https://oauth2.googleapis.com/token", body, null), "access_token");
        if (access.isEmpty()) {
            throw new IllegalStateException("Google did not return a token.");
        }
        return access;
    }

    private String facebookToken(String code, String platform) {
        // POST form (not a pre-encoded GET query). RestTemplate.getForObject(String)
        // re-encodes % in redirect_uri so Meta sees a relative value and returns
        // "redirect_uri isn't an absolute URI" even when APP_PUBLIC_BASE_URL is correct.
        Map<String, String> form = new LinkedHashMap<String, String>();
        form.put("client_id", properties.getFacebookAppId());
        form.put("redirect_uri", redirect(platform));
        form.put("client_secret", properties.getFacebookAppSecret());
        form.put("code", code);
        JsonNode body;
        try {
            body = postForm("https://graph.facebook.com/v21.0/oauth/access_token", form, null);
        } catch (RuntimeException ex) {
            throw new IllegalStateException(graphMessage(ex, "Facebook did not return a token."));
        }
        String token = text(body, "access_token");
        if (token.isEmpty()) {
            String err = text(body.path("error"), "message");
            throw new IllegalStateException(blank(err) ? "Facebook did not return a token." : err);
        }
        return token;
    }

    /** Stores the page id and page access token used to send Messenger replies. */
    private void attachFacebookPage(CompanyChannel row, String userToken) {
        JsonNode page;
        try {
            page = first(get("https://graph.facebook.com/v21.0/me/accounts?fields=id,name,access_token&access_token=" + enc(userToken)));
        } catch (RuntimeException ex) {
            return;
        }
        if (page == null) {
            return;
        }
        String id = text(page, "id");
        String pageToken = text(page, "access_token");
        if (!id.isEmpty()) {
            row.setPageId(id);
        }
        if (!pageToken.isEmpty()) {
            row.setPageAccessToken(pageToken);
        }
        // Subscription happens in background syncAfterConnect, not here.
    }

    private void subscribeMessenger(String pageId, String pageToken) {
        // One call with every field: a second subscribed_apps POST replaces the
        // field list, so subscribing leadgen separately dropped messages.
        // message_deliveries/message_reads/message_echoes let the portal show
        // real delivery state instead of assuming a saved reply was received.
        String fields = "messages,messaging_postbacks,message_deliveries,message_reads,message_echoes,leadgen";
        try {
            String url = "https://graph.facebook.com/v21.0/" + enc(pageId)
                    + "/subscribed_apps?subscribed_fields=" + fields + "&access_token=" + enc(pageToken);
            http.postForObject(url, null, String.class);
        } catch (RuntimeException ex) {
            // Retry without leadgen (harmless if leads_retrieval is not approved yet),
            // but never drop the messaging fields.
            try {
                String url = "https://graph.facebook.com/v21.0/" + enc(pageId)
                        + "/subscribed_apps?subscribed_fields=messages,messaging_postbacks,message_deliveries,message_reads,message_echoes&access_token="
                        + enc(pageToken);
                http.postForObject(url, null, String.class);
            } catch (RuntimeException ignored) {
                // The company stays connected. Messenger delivery starts once the page subscription succeeds.
            }
        }
    }

    /**
     * Prefer a Page (Social publisher + Messenger). Ad accounts are optional —
     * a Graph error on me/adaccounts must not fail Connect when Pages exist.
     */
    private JsonNode facebookAccount(String token) {
        try {
            JsonNode page = first(get("https://graph.facebook.com/v21.0/me/accounts?fields=id,name&access_token=" + enc(token)));
            if (page != null) {
                return page;
            }
        } catch (RuntimeException ex) {
            log.warn("Facebook me/accounts failed: {}", sanitize(ex.getMessage()));
        }
        try {
            JsonNode ads = first(get("https://graph.facebook.com/v21.0/me/adaccounts?fields=id,name,account_id&access_token=" + enc(token)));
            if (ads != null) {
                return ads;
            }
        } catch (RuntimeException ex) {
            log.warn("Facebook me/adaccounts failed: {}", sanitize(ex.getMessage()));
        }
        throw new IllegalStateException("No Facebook Page was returned. Sign in with the personal profile that admins the Page (not as the Page itself), select the business and Page, then try again.");
    }

    private JsonNode tiktokToken(String code) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("app_id", properties.getTiktokAppId());
        body.put("secret", properties.getTiktokAppSecret());
        body.put("auth_code", code);
        JsonNode data = postJson("https://business-api.tiktok.com/open_api/v1.3/oauth2/access_token/", body).path("data");
        if (text(data, "access_token").isEmpty()) {
            throw new IllegalStateException("TikTok did not return a token.");
        }
        return data;
    }

    private JsonNode xhsToken(String code) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("app_id", properties.getXhsAppId());
        body.put("secret", properties.getXhsAppSecret());
        body.put("auth_code", code);
        JsonNode root = postJson("https://adapi.xiaohongshu.com/api/open/oauth2/access_token", body);
        JsonNode data = root.has("data") ? root.path("data") : root;
        if (text(data, "access_token").isEmpty()) {
            throw new IllegalStateException("Xiaohongshu did not return a token.");
        }
        return data;
    }

    private void pull(CompanyChannel row) {
        if (row.getAccessToken() == null || row.getAccessToken().isEmpty() || row.getAccountId() == null || row.getAccountId().isEmpty()) {
            row.setInsightsStatus("error");
            row.setInsightsError("No login token stored. Reconnect this channel.");
            row.setSyncedAt(Instant.now());
            return;
        }
        try {
            if (("facebook".equals(row.getPlatform()) || "instagram".equals(row.getPlatform()))
                    && socialInsightsService != null) {
                // Full 30d vs previous-30d insights cache (Analytics + Funnel
                // Builder); also updates the legacy counters below.
                socialInsightsService.syncChannel(row);
                return;
            } else if ("facebook".equals(row.getPlatform())) {
                pullFacebook(row);
            } else if ("instagram".equals(row.getPlatform())) {
                pullInstagram(row);
            } else if ("tiktok".equals(row.getPlatform())) {
                pullTikTok(row);
            } else {
                row.setInsightsStatus("unsupported");
                row.setInsightsError(null);
                row.setSyncedAt(Instant.now());
                return;
            }
            row.setInsightsStatus("ok");
            row.setInsightsError(null);
        } catch (RuntimeException ex) {
            // Connect must still save the channel, but the failure is no longer
            // silent: Funnel Builder shows this status instead of fake zeros.
            log.warn("Channel insights pull failed platform={}: {}", row.getPlatform(), sanitize(ex.getMessage()));
            row.setInsightsStatus("error");
            if (("facebook".equals(row.getPlatform()) || "instagram".equals(row.getPlatform()))
                    && blank(row.getGrantedScopes()) && !blank(row.getAccessToken())) {
                row.setGrantedScopes(grantedScopes(row.getAccessToken()));
            }
            row.setInsightsError(insightsErrorMessage(row.getPlatform(), ex.getMessage(), row.getGrantedScopes()));
        }
        row.setSyncedAt(Instant.now());
    }

    static String insightsErrorMessage(String platform, String raw) {
        return insightsErrorMessage(platform, raw, null);
    }

    /**
     * Only call it "permission missing" when the granted-scope list proves the
     * permission was not granted (or Meta names it). A generic Graph error
     * ((#10), (#100), OAuth) with the permission granted is reported as-is —
     * telling the owner to reconnect again would loop forever.
     */
    static String insightsErrorMessage(String platform, String raw, String grantedScopes) {
        String msg = raw == null ? "" : raw;
        String lower = msg.toLowerCase();
        String needed = "instagram".equals(platform) ? "instagram_manage_insights"
                : "facebook".equals(platform) ? "read_insights" : "";
        boolean granted = !needed.isEmpty() && grantedScopes != null
                && ("," + grantedScopes + ",").contains("," + needed + ",");
        boolean knownMissing = !needed.isEmpty() && grantedScopes != null && !grantedScopes.trim().isEmpty() && !granted;
        if (!needed.isEmpty() && (knownMissing || lower.contains(needed))) {
            if ("instagram".equals(platform)) {
                return "Instagram insights unavailable (optional): instagram_manage_insights is not added/granted. "
                        + "IG connect, comments and DMs work without it. To enable reach: developers.facebook.com > "
                        + "antcoreAI app > Use cases > Manage Instagram messaging and content > Customize > "
                        + "Add permission instagram_manage_insights, then reconnect Instagram.";
            }
            return "read_insights was not granted. In developers.facebook.com open the antcoreAI app > Use cases > "
                    + "Manage everything on your Page > Customize > Add permission read_insights (if a Facebook Login "
                    + "for Business configuration is used, add read_insights to that configuration's permissions "
                    + "instead — reconnecting alone never asks for it). Then Disconnect and reconnect Facebook, "
                    + "granting the permission.";
        }
        String clean = msg.replaceAll("(?i)access_token=[^&\\s\"]+", "access_token=<redacted>").trim();
        if (clean.length() > 240) {
            clean = clean.substring(0, 237) + "...";
        }
        if (granted && !clean.isEmpty()) {
            return needed + " is granted, but Meta returned: " + clean;
        }
        return clean.isEmpty() ? "Insights pull failed. Use Refresh insights to retry." : clean;
    }

    /** Permissions Meta actually granted this user token, comma-separated; empty string when unknown. */
    private String grantedScopes(String userToken) {
        if (blank(userToken)) {
            return "";
        }
        try {
            JsonNode data = get("https://graph.facebook.com/v21.0/me/permissions?access_token=" + enc(userToken)).path("data");
            StringBuilder out = new StringBuilder();
            if (data.isArray()) {
                for (JsonNode perm : data) {
                    if ("granted".equals(text(perm, "status"))) {
                        if (out.length() > 0) {
                            out.append(",");
                        }
                        out.append(text(perm, "permission"));
                    }
                }
            }
            return out.toString();
        } catch (RuntimeException ex) {
            log.warn("Meta me/permissions failed: {}", sanitize(ex.getMessage()));
            return "";
        }
    }

    private void pullInstagram(CompanyChannel row) {
        long until = Instant.now().getEpochSecond();
        long since = until - 28L * 24L * 3600L;
        JsonNode data = get("https://graph.facebook.com/v21.0/" + enc(row.getAccountId())
                + "/insights?metric=reach,views&period=day&since=" + since + "&until=" + until
                + "&access_token=" + enc(row.getAccessToken())).path("data");
        long reach = 0;
        long views = 0;
        if (data.isArray()) {
            for (JsonNode metric : data) {
                long total = 0;
                JsonNode values = metric.path("values");
                if (values.isArray()) {
                    for (JsonNode value : values) {
                        total += value.path("value").asLong(0);
                    }
                }
                String name = metric.path("name").asText("");
                if ("reach".equals(name)) {
                    reach = total;
                }
                if ("views".equals(name)) {
                    views = total;
                }
            }
        }
        long interactions = 0;
        try {
            JsonNode extra = get("https://graph.facebook.com/v21.0/" + enc(row.getAccountId())
                    + "/insights?metric=total_interactions&period=day&metric_type=total_value&since=" + since
                    + "&until=" + until + "&access_token=" + enc(row.getAccessToken())).path("data");
            if (extra.isArray()) {
                for (JsonNode metric : extra) {
                    interactions += metric.path("total_value").path("value").asLong(0);
                }
            }
        } catch (RuntimeException ignored) {
            // Reach/views already pulled; interactions are a bonus metric.
        }
        row.setReachCount(Long.valueOf(reach));
        row.setImpressionCount(Long.valueOf(views > 0 ? views : reach));
        row.setClickCount(Long.valueOf(interactions));
        row.setInsightsPeriod("days_28");
    }

    private void pullFacebook(CompanyChannel row) {
        String id = row.getAccountId();
        if (id.startsWith("act_")) {
            JsonNode data = first(get("https://graph.facebook.com/v21.0/" + enc(id)
                    + "/insights?fields=reach,impressions,clicks,ctr,spend&date_preset=last_30d&access_token="
                    + enc(row.getAccessToken())));
            if (data == null) {
                return;
            }
            row.setReachCount(Long.valueOf(data.path("reach").asLong(0)));
            row.setImpressionCount(Long.valueOf(data.path("impressions").asLong(0)));
            row.setClickCount(Long.valueOf(data.path("clicks").asLong(0)));
            row.setSpendAmount(Double.valueOf(data.path("spend").asDouble(0)));
            row.setInsightsPeriod("last_30d");
            return;
        }
        // Page insights need the Page access token; the user token stored in
        // accessToken is rejected by Meta for this edge. Try Page token first,
        // fall back to the user token (legacy rows without a Page token).
        // page_impressions deprecated (Meta, 15 Nov 2025) -> page_media_view.
        JsonNode data;
        String pageToken = blank(row.getPageAccessToken()) ? "" : row.getPageAccessToken();
        String userToken = blank(row.getAccessToken()) ? "" : row.getAccessToken();
        String primary = pageToken.isEmpty() ? userToken : pageToken;
        try {
            data = pageInsights(id, primary);
        } catch (RuntimeException ex) {
            String other = primary.equals(pageToken) ? userToken : pageToken;
            if (other.isEmpty() || other.equals(primary)) {
                throw ex;
            }
            data = pageInsights(id, other);
        }
        long views = 0;
        long engagements = 0;
        if (data.isArray()) {
            for (JsonNode metric : data) {
                long total = 0;
                JsonNode values = metric.path("values");
                if (values.isArray()) {
                    for (JsonNode value : values) {
                        total += value.path("value").asLong(0);
                    }
                }
                String name = metric.path("name").asText("");
                if ("page_media_view".equals(name) || "page_impressions".equals(name)) {
                    views = total;
                }
                if ("page_post_engagements".equals(name)) {
                    engagements = total;
                }
            }
        }
        row.setImpressionCount(Long.valueOf(views));
        row.setReachCount(Long.valueOf(views));
        row.setClickCount(Long.valueOf(engagements));
        row.setInsightsPeriod("days_28");
    }

    private JsonNode pageInsights(String pageId, String token) {
        return get("https://graph.facebook.com/v21.0/" + enc(pageId)
                + "/insights?metric=page_media_view,page_post_engagements&period=days_28&access_token="
                + enc(token)).path("data");
    }

    private void pullTikTok(CompanyChannel row) {
        String url = "https://business-api.tiktok.com/open_api/v1.3/report/integrated/get/?advertiser_id="
                + enc(row.getAccountId())
                + "&report_type=BASIC&data_level=AUCTION_ADVERTISER&dimensions=[%22advertiser_id%22]"
                + "&metrics=[%22impressions%22,%22clicks%22,%22spend%22,%22reach%22]";
        HttpHeaders headers = new HttpHeaders();
        headers.set("Access-Token", row.getAccessToken());
        ResponseEntity<String> response = http.exchange(url, HttpMethod.GET, new HttpEntity<String>(headers), String.class);
        JsonNode list = read(response.getBody()).path("data").path("list");
        if (!list.isArray() || list.size() == 0) {
            return;
        }
        JsonNode metrics = list.get(0).path("metrics");
        row.setImpressionCount(Long.valueOf(metrics.path("impressions").asLong(0)));
        row.setClickCount(Long.valueOf(metrics.path("clicks").asLong(0)));
        row.setReachCount(Long.valueOf(metrics.path("reach").asLong(metrics.path("impressions").asLong(0))));
        row.setSpendAmount(Double.valueOf(metrics.path("spend").asDouble(0)));
        row.setInsightsPeriod("last_30d");
    }

    private String authorizeUrl(String platform, String state, String verifier) {
        if ("facebook".equals(platform)) {
            // public_profile must be requested explicitly: without it (and its
            // Advanced Access) Meta blocks the dialog for profiles with no app
            // role with "Feature unavailable ... updating additional details".
            // Messenger lead inbox needs pages_messaging + pages_manage_metadata
            // (subscribe Page to messages). Enable those on a Meta Pages/Messenger
            // use case first or login returns Invalid Scopes.
            // pages_read_engagement: pull Page feed/comments.
            // pages_read_user_content: required dependency of pages_manage_engagement;
            // Meta rejects login with Invalid Scopes if the Pages use case lacks it.
            // pages_manage_engagement: POST AI replies on those comments.
            // pages_manage_posts: schedule/publish. Messenger scopes for DM inbox.
            // ads_management: create/edit/pause ads in Analytics (owner-confirm,
            // created paused, no auto-spend). Create & manage ads use case is
            // on the app (verified 2027-01-01), so no Invalid Scopes.
            // leads_retrieval + pages_manage_ads: Lead Ads form leads. Requested
            // now so testing works under Standard Access for app-role users /
            // Page admins (auth_type=rerequest re-asks on reconnect); Advanced
            // Access for customer Pages is the separate ads submission, NOT
            // the core App Review list. The Capture & manage ad leads use
            // case must be on the app or login returns Invalid Scopes. If a
            // Login for Business config_id is set, add these two permissions
            // to that configuration instead (scope is not sent then).
            // read_insights + instagram_manage_insights: FB Page + IG account
            // insights (views/follows/interactions/visits, 30d vs previous
            // 30d) for Analytics Social Insights + Funnel Builder strategy.
            // Standard Access testing works for app-role users / Page admins
            // on reconnect; Advanced Access for customer Pages belongs to
            // App Review. With a Login for Business config_id, add both
            // permissions to that configuration instead (scope not sent).
            // instagram_basic: Enable Instagram from Facebook Page reads the
            // Page's linked IG account with the Page token from THIS login.
            // Without it Meta silently omits instagram_business_account and
            // Enable fails even for the Page admin. The Instagram use case
            // is already on the app (the instagram login below requests it),
            // so this cannot trigger Invalid Scopes on its own. With a
            // Login for Business config_id, add instagram_basic to that
            // configuration instead (scope is not sent then).
            // instagram_manage_messages/comments: Facebook connect auto-enables
            // the Page's linked IG account (saveMetaPage), and IG DM sync
            // (/{page}/conversations?platform=instagram) needs
            // instagram_manage_messages. Requesting only instagram_basic here
            // connected IG with a token that could read media (20 posts) but
            // silently imported 0 DMs (Nuvo, 2026-12-30). The Instagram use
            // case is already on the app (instagram login requests these),
            // so this cannot trigger Invalid Scopes on its own. With a
            // Login for Business config_id, add both permissions to that
            // configuration instead (scope is not sent then).
            return facebookDialog(platform, state,
                    "public_profile,instagram_basic,instagram_manage_comments,instagram_manage_messages,instagram_manage_insights,ads_read,ads_management,read_insights,business_management,pages_show_list,pages_read_engagement,pages_read_user_content,pages_manage_engagement,pages_manage_posts,pages_messaging,pages_manage_metadata,leads_retrieval,pages_manage_ads");
        }
        if ("facebook-groups".equals(platform)) {
            return facebookDialog(platform, state, "public_profile,groups_access_member_info");
        }
        if ("instagram".equals(platform)) {
            // Facebook account login → Page → linked Instagram professional account.
            // instagram_manage_insights is OPTIONAL (Funnel Builder reach only)
            // and deliberately NOT requested here: if the permission is not
            // added to the app's Instagram use case, Meta rejects the whole
            // login with Invalid Scopes and IG connect is blocked. Add it in
            // developers.facebook.com > antcoreAI > Use cases > Manage
            // Instagram messaging and content > Customize > Add permission,
            // then reconnect to grant insights separately.
            return facebookDialog(platform, state,
                    "public_profile,instagram_basic,instagram_content_publish,instagram_manage_comments,instagram_manage_messages,pages_show_list,pages_read_engagement,business_management",
                    "{\"setup\":{\"channel\":\"IG_API_ONBOARDING\"}}");
        }
        if ("tiktok".equals(platform)) {
            return "https://business-api.tiktok.com/portal/auth?app_id=" + enc(properties.getTiktokAppId())
                    + "&redirect_uri=" + enc(redirect(platform))
                    + "&state=" + enc(state);
        }
        if ("xhs".equals(platform)) {
            return "https://ad.xiaohongshu.com/aurora/openApiAuth?appId=" + enc(properties.getXhsAppId())
                    + "&redirectUri=" + enc(redirect(platform))
                    + "&state=" + enc(state)
                    + "&scope=" + enc("[\"report_service\"]");
        }
        if ("linkedin".equals(platform)) {
            return "https://www.linkedin.com/oauth/v2/authorization?response_type=code&client_id="
                    + enc(properties.getLinkedinClientId())
                    + "&redirect_uri=" + enc(redirect(platform))
                    + "&state=" + enc(state)
                    + "&scope=" + enc("openid profile w_organization_social");
        }
        if ("x".equals(platform)) {
            return "https://x.com/i/oauth2/authorize?response_type=code&client_id=" + enc(properties.getXClientId())
                    + "&redirect_uri=" + enc(redirect(platform))
                    + "&scope=" + enc("tweet.read users.read offline.access")
                    + "&state=" + enc(state)
                    + "&code_challenge=" + enc(codeChallenge(verifier))
                    + "&code_challenge_method=S256";
        }
        if ("youtube-shorts".equals(platform)) {
            return googleDialog(platform, state, YOUTUBE_SCOPE);
        }
        if ("google-business".equals(platform)) {
            return googleDialog(platform, state, BUSINESS_SCOPE);
        }
        throw new IllegalArgumentException("Unknown channel.");
    }

    private String facebookDialog(String platform, String state, String scope) {
        return facebookDialog(platform, state, scope, null);
    }

    /**
     * Meta login dialog. With a Facebook Login for Business configuration id
     * (META_FACEBOOK_LOGIN_CONFIG_ID / META_INSTAGRAM_LOGIN_CONFIG_ID) Meta
     * shows business-portfolio + Page/IG asset selection and the permissions
     * come from that configuration, so no scope is sent. Without one, classic
     * Facebook Login: Meta authorizes the personal profile that admins the
     * Page — if the browser is currently acting as the Page profile, Meta
     * forces a switch to that personal profile first (forced_account_switch).
     * That switch is Meta-side and cannot be skipped from here; the portal
     * guidance pop-out explains it before redirecting.
     */
    private String facebookDialog(String platform, String state, String scope, String extras) {
        String url = "https://www.facebook.com/v21.0/dialog/oauth?client_id=" + enc(properties.getFacebookAppId())
                + "&redirect_uri=" + enc(redirect(platform))
                + "&state=" + enc(state)
                + "&response_type=code";
        String configId = configIdFor(platform);
        if (!blank(configId)) {
            return url + "&config_id=" + enc(configId.trim());
        }
        url = url + "&auth_type=rerequest&return_scopes=true&scope=" + enc(scope);
        if (!blank(extras)) {
            url = url + "&extras=" + enc(extras);
        }
        return url;
    }

    private String configIdFor(String platform) {
        if ("instagram".equals(platform) && !blank(properties.getInstagramLoginConfigId())) {
            return properties.getInstagramLoginConfigId();
        }
        if ("facebook".equals(platform) || "instagram".equals(platform)) {
            return properties.getFacebookLoginConfigId();
        }
        return "";
    }

    private String googleDialog(String platform, String state, String scope) {
        return "https://accounts.google.com/o/oauth2/v2/auth?client_id=" + enc(properties.getGoogleClientId())
                + "&redirect_uri=" + enc(googleRedirect())
                + "&response_type=code&access_type=offline&prompt=select_account&state=" + enc(state)
                + "&scope=" + enc(scope);
    }

    /** Same URI already allowed on the Google client used for Search Console. */
    private String googleRedirect() {
        return base() + "/api/oauth/google/callback";
    }

    private void requireApp(String platform) {
        if ("facebook".equals(platform) || "instagram".equals(platform) || "facebook-groups".equals(platform)) {
            String label = "facebook".equals(platform) ? "Facebook" : "instagram".equals(platform) ? "Instagram" : "Facebook Groups";
            requirePair(label, properties.getFacebookAppId(), properties.getFacebookAppSecret(), "META_APP_ID", "META_APP_SECRET");
            return;
        }
        if ("tiktok".equals(platform)) {
            requirePair("TikTok", properties.getTiktokAppId(), properties.getTiktokAppSecret(), "TIKTOK_APP_ID", "TIKTOK_APP_SECRET");
            return;
        }
        if ("xhs".equals(platform)) {
            requirePair("Xiaohongshu", properties.getXhsAppId(), properties.getXhsAppSecret(), "XHS_APP_ID", "XHS_APP_SECRET");
            return;
        }
        if ("linkedin".equals(platform)) {
            requirePair("LinkedIn", properties.getLinkedinClientId(), properties.getLinkedinClientSecret(), "LINKEDIN_CLIENT_ID", "LINKEDIN_CLIENT_SECRET");
            return;
        }
        if ("x".equals(platform)) {
            requirePair("X", properties.getXClientId(), properties.getXClientSecret(), "X_CLIENT_ID", "X_CLIENT_SECRET");
            return;
        }
        if ("youtube-shorts".equals(platform)) {
            requirePair("YouTube Shorts", properties.getGoogleClientId(), properties.getGoogleClientSecret(), "GOOGLE_CLIENT_ID", "GOOGLE_CLIENT_SECRET");
            return;
        }
        if ("google-business".equals(platform)) {
            requirePair("Google Business", properties.getGoogleClientId(), properties.getGoogleClientSecret(), "GOOGLE_CLIENT_ID", "GOOGLE_CLIENT_SECRET");
        }
    }

    private static void requirePair(String label, String id, String secret, String idVar, String secretVar) {
        if (blank(id)) {
            throw new IllegalArgumentException(label + " login needs " + idVar + " on the server.");
        }
        if (blank(secret)) {
            throw new IllegalArgumentException(label + " login needs " + secretVar + " on the server.");
        }
    }

    private String redirect(String platform) {
        return base() + "/api/channels/callback/" + platform;
    }

    private String portalRedirect(String platform, String result) {
        return portalRedirect(platform, result, null);
    }

    private String portalRedirect(String platform, String result, String detail) {
        String url = base() + "/login?channel=" + enc(platform) + "&result=" + enc(result);
        if (!blank(detail) && !"connected".equals(result)) {
            String shortDetail = sanitize(detail);
            if (shortDetail.length() > 500) {
                shortDetail = shortDetail.substring(0, 500);
            }
            url = url + "&reason=" + enc(shortDetail);
        }
        return url;
    }

    private static String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("(?i)(access_token|client_secret|code)=[^&\\s]+", "$1=[redacted]")
                .replace("<EOL>", " ")
                .replaceAll("[\\r\\n]+", " ")
                .trim();
    }

    /** Google's JSON error, or a direct instruction when the Business Profile API is still off. */
    static String googleApiMessage(String body) {
        String message = jsonStringField(body, "message");
        if (message.isEmpty()) {
            return "Google Business did not return an account.";
        }
        String lower = message.toLowerCase();
        if (lower.contains("has not been used") || lower.contains("it is disabled") || lower.contains("access not configured")) {
            String project = projectNumber(message);
            String link = "https://console.developers.google.com/apis/api/mybusinessaccountmanagement.googleapis.com/overview"
                    + (project.isEmpty() ? "" : "?project=" + project);
            return "Turn on the My Business Account Management API in Google Cloud, wait a few minutes, then connect again. " + link;
        }
        return message;
    }

    private static String projectNumber(String message) {
        String lower = message.toLowerCase();
        int marker = lower.indexOf("project ");
        if (marker < 0) {
            return "";
        }
        int start = marker + "project ".length();
        int end = start;
        while (end < message.length() && Character.isDigit(message.charAt(end))) {
            end++;
        }
        return end > start ? message.substring(start, end) : "";
    }

    private static String jsonStringField(String body, String field) {
        if (body == null || field == null) {
            return "";
        }
        String needle = "\"" + field + "\"";
        int start = body.indexOf(needle);
        if (start < 0) {
            return "";
        }
        int colon = body.indexOf(':', start + needle.length());
        if (colon < 0) {
            return "";
        }
        int quote = body.indexOf('"', colon + 1);
        if (quote < 0) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = quote + 1; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '\\' && i + 1 < body.length()) {
                out.append(body.charAt(i + 1));
                i++;
                continue;
            }
            if (c == '"') {
                break;
            }
            out.append(c);
        }
        return out.toString().trim();
    }

    private static String graphMessage(RuntimeException ex, String fallback) {
        if (ex instanceof RestClientResponseException) {
            String body = ((RestClientResponseException) ex).getResponseBodyAsString();
            if (body != null && body.contains("\"message\"")) {
                int start = body.indexOf("\"message\"");
                int colon = body.indexOf(':', start);
                int quote1 = body.indexOf('"', colon + 1);
                int quote2 = quote1 < 0 ? -1 : body.indexOf('"', quote1 + 1);
                if (quote1 >= 0 && quote2 > quote1) {
                    String msg = body.substring(quote1 + 1, quote2).trim();
                    if (!msg.isEmpty()) {
                        return msg;
                    }
                }
            }
        }
        String msg = ex.getMessage();
        return blank(msg) ? fallback : msg;
    }

    /**
     * Absolute site origin for OAuth redirect_uri. Empty or relative values
     * (e.g. blank {@code APP_PUBLIC_BASE_URL}) become {@code https://antcore.ai}
     * so Meta does not reject with "redirect_uri isn't an absolute URI".
     */
    private String base() {
        return absolutePublicBase(properties.getPublicBaseUrl());
    }

    static String absolutePublicBase(String configured) {
        String base = configured == null ? "" : configured.trim();
        if (base.endsWith("/") && base.length() > 1) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.isEmpty() || "/".equals(base)) {
            return "https://antcore.ai";
        }
        String lower = base.toLowerCase();
        if (lower.equals("https://") || lower.equals("http://") || lower.equals("https:/") || lower.equals("http:/")) {
            return "https://antcore.ai";
        }
        if (!(lower.startsWith("https://") || lower.startsWith("http://"))) {
            // Path-only or scheme-less host: prefer https://host, else production origin.
            if (base.startsWith("/") || base.contains("://")) {
                return "https://antcore.ai";
            }
            base = "https://" + base;
        }
        try {
            URI uri = URI.create(base);
            if (uri.getScheme() == null || uri.getHost() == null || uri.getHost().isEmpty()) {
                return "https://antcore.ai";
            }
            String scheme = uri.getScheme().toLowerCase();
            if (!"https".equals(scheme) && !"http".equals(scheme)) {
                return "https://antcore.ai";
            }
            String rebuilt = scheme + "://" + uri.getHost();
            if (uri.getPort() > 0) {
                rebuilt = rebuilt + ":" + uri.getPort();
            }
            return rebuilt;
        } catch (IllegalArgumentException ex) {
            return "https://antcore.ai";
        }
    }

    private static Map<String, Object> disconnected(String platform) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("platform", platform);
        out.put("connected", Boolean.FALSE);
        return out;
    }

    private Map<String, Object> savedView(CompanyChannel row) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("platform", row.getPlatform());
        out.put("connected", Boolean.TRUE);
        out.put("accountName", row.getAccountName());
        out.put("connectionNote", row.getConnectionNote());
        out.put("syncStarted", Boolean.TRUE);
        out.put("message", "Connected. Posts, comments and leads are syncing in the background.");
        if ("facebook".equals(row.getPlatform())) {
            CompanyChannel ig = channels.findByTenantIdAndPlatform(row.getTenantId(), "instagram").orElse(null);
            boolean igConnected = ig != null && ig.hasLogin();
            out.put("instagramConnected", Boolean.valueOf(igConnected));
            out.put("instagramAccountName", igConnected ? ig.getAccountName() : null);
        }
        return out;
    }

    private JsonNode get(String url) {
        // URI.create keeps already-encoded query values; String overloads re-encode %.
        return read(http.getForObject(URI.create(url), String.class));
    }

    private JsonNode getBearer(String url, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + token);
        ResponseEntity<String> response = http.exchange(URI.create(url), HttpMethod.GET, new HttpEntity<String>(headers), String.class);
        return read(response.getBody());
    }

    private JsonNode postJson(String url, Map<String, String> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = http.postForEntity(url, new HttpEntity<Map<String, String>>(body, headers), String.class);
        return read(response.getBody());
    }

    private JsonNode postForm(String url, Map<String, String> body, HttpHeaders extra) {
        HttpHeaders headers = extra == null ? new HttpHeaders() : extra;
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        StringBuilder encoded = new StringBuilder();
        for (Map.Entry<String, String> entry : body.entrySet()) {
            if (encoded.length() > 0) {
                encoded.append('&');
            }
            encoded.append(enc(entry.getKey())).append('=').append(enc(entry.getValue()));
        }
        ResponseEntity<String> response = http.postForEntity(url, new HttpEntity<String>(encoded.toString(), headers), String.class);
        return read(response.getBody());
    }

    private JsonNode read(String raw) {
        try {
            return objectMapper.readTree(raw == null ? "{}" : raw);
        } catch (Exception ex) {
            throw new IllegalStateException("The channel returned an unreadable response.");
        }
    }

    private static JsonNode first(JsonNode root) {
        JsonNode data = root == null ? null : root.path("data");
        if (data != null && data.isArray() && data.size() > 0) {
            return data.get(0);
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.path(field).isMissingNode() || node.path(field).isNull()) {
            return "";
        }
        return node.path(field).asText("");
    }

    private static String tokenField(JsonNode root, String field) {
        String direct = text(root, field);
        if (!direct.isEmpty()) {
            return direct;
        }
        JsonNode data = root == null ? null : root.path("data");
        if (data != null && data.isArray() && data.size() > 0) {
            return text(data.get(0), field);
        }
        if (data != null && data.isObject()) {
            return text(data, field);
        }
        return "";
    }

    static String normalize(String platform) {
        String value = platform == null ? "" : platform.trim().toLowerCase();
        if ("whatsapp".equals(value)) {
            throw new IllegalArgumentException("WhatsApp connects with this company's phone number ID.");
        }
        if ("telegram".equals(value)) {
            throw new IllegalArgumentException("Telegram connects with this company's bot token.");
        }
        if ("facebook".equals(value) || "instagram".equals(value) || "facebook-groups".equals(value)
                || "tiktok".equals(value) || "xhs".equals(value) || "linkedin".equals(value)
                || "x".equals(value) || "youtube-shorts".equals(value) || "google-business".equals(value)) {
            return value;
        }
        throw new IllegalArgumentException("Unknown channel.");
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty() || "changeme".equalsIgnoreCase(value.trim());
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException ex) {
            return "";
        }
    }

    private static String basic(String id, String secret) {
        try {
            String raw = (id == null ? "" : id) + ":" + (secret == null ? "" : secret);
            return Base64.getEncoder().encodeToString(raw.getBytes("UTF-8"));
        } catch (java.io.UnsupportedEncodingException ex) {
            return "";
        }
    }

    private static String codeVerifier() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String codeChallenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot start X login.");
        }
    }

    static final class PageChoice {
        private final String id;
        private final String name;
        private final String pageToken;
        private final String igId;
        private final String igName;

        PageChoice(String id, String name, String pageToken, String igId, String igName) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.pageToken = pageToken == null ? "" : pageToken;
            this.igId = igId == null ? "" : igId;
            this.igName = igName == null ? "" : igName;
        }
    }

    static final class Selection {
        private final String tenantCode;
        private final String platform;
        private final String userToken;
        private final List<PageChoice> pages;
        private final long created;

        Selection(String tenantCode, String platform, String userToken, List<PageChoice> pages, long created) {
            this.tenantCode = tenantCode;
            this.platform = platform;
            this.userToken = userToken;
            this.pages = pages;
            this.created = created;
        }
    }

    private static final class Pending {
        private final String tenantCode;
        private final String platform;
        private final long created;
        private final String verifier;

        private Pending(String tenantCode, String platform, long created, String verifier) {
            this.tenantCode = tenantCode;
            this.platform = platform;
            this.created = created;
            this.verifier = verifier;
        }
    }
}
