package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.PerplexityProperties;
import com.clinicbot.config.YouComProperties;
import com.clinicbot.domain.GeoCheck;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GeoCheckRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GEO automatic checks (Angeline, 2026-12-30): Antcore asks the AI engines
 * itself — ChatGPT (OpenAI API), Gemini, Perplexity — the company's tracked
 * queries and records mentioned/cited from the real answer, with model +
 * excerpt as evidence. API answers are not identical to the consumer apps,
 * so results are labelled API checks; manual recording stays as ground truth.
 *
 * Keys: ChatGPT/Gemini reuse the AI Engine keys (platform OPENAI_API_KEY /
 * GEMINI_API_KEY in Smart Routing, company BYOK key in BYOK mode).
 * Perplexity needs platform PERPLEXITY_API_KEY. No key = that engine is
 * not-configured and is skipped — never faked.
 */
@Service
public class GeoAutoCheckService {

    private static final Logger log = LoggerFactory.getLogger(GeoAutoCheckService.class);

    public static final int MAX_QUERIES = 10;
    public static final List<String> AUTO_ENGINES = Arrays.asList("CHATGPT", "GEMINI", "PERPLEXITY", "YOUCOM");
    /** You.com results are cached per company+query for a week (cost guard). */
    static final Duration YOUCOM_CACHE_TTL = Duration.ofDays(7);
    static final String YOUCOM_CREDITS_NOTE =
            "Malaysia search results (country=MY). Free credits expire 60-90 days after signup "
                    + "- claim them at you.com/platform only when ready to use them.";
    /** Manual Run now at most once per day per company (cost guard). */
    static final Duration MANUAL_MIN_INTERVAL = Duration.ofHours(20);
    static final Duration WEEKLY_MIN_INTERVAL = Duration.ofDays(6);

    private static final String SYSTEM_PROMPT =
            "You are a helpful assistant answering a customer looking for a local business in Malaysia. "
                    + "Recommend specific real businesses by name where you can, in a ranked list, "
                    + "and include their website links when you know them. Be concise.";

    private static final List<String> KNOWN_CITIES = Arrays.asList(
            "Kuala Lumpur", "Johor Bahru", "Petaling Jaya", "Shah Alam", "Subang Jaya",
            "Penang", "George Town", "Ipoh", "Kuching", "Kota Kinabalu", "Melaka",
            "Seremban", "Kuantan", "Klang", "Putrajaya", "Cyberjaya", "TTDI", "Bangsar",
            "Sri Petaling", "Kuchai Lama", "Cheras", "Ampang", "Mont Kiara", "KL");

    private final GeoCheckRepository geoCheckRepository;
    private final TenantRepository tenantRepository;
    private final LlmChatService llmChatService;
    private final CompanyModelKeyService companyModelKeyService;
    private final OpenAiProperties openAiProperties;
    private final GeminiProperties geminiProperties;
    private final PerplexityProperties perplexityProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private AppProperties appProperties;
    private YouComProperties youComProperties = new YouComProperties();

    // Background manual runs: a full GEO run is ~20 AI calls and can take
    // minutes, far past the gateway timeout, so Run now must never block the
    // HTTP request (2027-01-02 Gateway Time-out while backend completed).
    // In-memory per-tenant state is enough: results/history live in GeoCheck
    // rows + tenant last-run fields, so a restart loses only the spinner.
    private final ExecutorService runExecutor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "geo-run");
        thread.setDaemon(true);
        return thread;
    });
    private final ConcurrentHashMap<Long, RunState> runStates = new ConcurrentHashMap<Long, RunState>();

    static class RunState {
        volatile String status = "running"; // running | completed | failed
        volatile Instant startedAt = Instant.now();
        volatile Instant finishedAt;
        volatile Map<String, Object> result;
        volatile String message;
    }

    public GeoAutoCheckService(GeoCheckRepository geoCheckRepository,
                               TenantRepository tenantRepository,
                               LlmChatService llmChatService,
                               CompanyModelKeyService companyModelKeyService,
                               OpenAiProperties openAiProperties,
                               GeminiProperties geminiProperties,
                               PerplexityProperties perplexityProperties,
                               RestTemplate restTemplate) {
        this.geoCheckRepository = geoCheckRepository;
        this.tenantRepository = tenantRepository;
        this.llmChatService = llmChatService;
        this.companyModelKeyService = companyModelKeyService;
        this.openAiProperties = openAiProperties;
        this.geminiProperties = geminiProperties;
        this.perplexityProperties = perplexityProperties;
        this.restTemplate = restTemplate;
    }

    @Autowired(required = false)
    public void setAppProperties(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Autowired(required = false)
    public void setYouComProperties(YouComProperties youComProperties) {
        if (youComProperties != null) {
            this.youComProperties = youComProperties;
        }
    }

    // ---------------------------------------------------------------- queries

    /** Stored queries, or auto-generated defaults when the company never edited them. */
    public List<String> queries(Tenant tenant) {
        List<String> stored = parseQueries(tenant == null ? null : tenant.getGeoQueries());
        return stored.isEmpty() ? defaultQueries(tenant) : stored;
    }

    public boolean queriesCustomised(Tenant tenant) {
        return !parseQueries(tenant == null ? null : tenant.getGeoQueries()).isEmpty();
    }

    static List<String> parseQueries(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<String>();
        for (String line : raw.split("\\r?\\n")) {
            String q = line.trim();
            if (q.isEmpty() || q.length() > 512) {
                continue;
            }
            if (seen.add(q.toLowerCase(Locale.ROOT)) && out.size() < MAX_QUERIES) {
                out.add(q);
            }
        }
        return out;
    }

    /** Defaults from industry + city in the business address. No business name in
     *  the query — that would bias the mention test. */
    public List<String> defaultQueries(Tenant tenant) {
        String industry = industryLabel(tenant);
        String city = cityOf(tenant);
        List<String> out = new ArrayList<String>();
        out.add("best " + industry + " in " + city);
        out.add(industry + " near " + city);
        out.add("top rated " + industry + " in " + city);
        out.add("recommended " + industry + " in Malaysia");
        out.add("where can I find a good " + industry + " in " + city + "?");
        return out;
    }

    static String industryLabel(Tenant tenant) {
        String raw = tenant == null ? null : tenant.getIndustryTemplate();
        if (raw == null || raw.trim().isEmpty()) {
            return "business";
        }
        return raw.replace('_', ' ').replace('-', ' ').trim().toLowerCase(Locale.ROOT);
    }

    static String cityOf(Tenant tenant) {
        String address = tenant == null ? null : tenant.getBusinessAddress();
        if (address != null) {
            for (String city : KNOWN_CITIES) {
                if (address.toLowerCase(Locale.ROOT).contains(city.toLowerCase(Locale.ROOT))) {
                    return "KL".equals(city) ? "Kuala Lumpur" : city;
                }
            }
        }
        return "Kuala Lumpur";
    }

    public List<String> saveQueries(Tenant tenant, List<String> raw) {
        List<String> cleaned = parseQueries(raw == null ? null : String.join("\n", raw));
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Add at least one tracked query (one per line, max " + MAX_QUERIES + ").");
        }
        tenant.setGeoQueries(String.join("\n", cleaned));
        tenant.setGeoQueriesSavedAt(java.time.Instant.now());
        tenantRepository.save(tenant);
        return cleaned;
    }

    public void setAutoEnabled(Tenant tenant, boolean enabled) {
        tenant.setGeoAutoEnabled(enabled);
        tenant.setGeoQueriesSavedAt(java.time.Instant.now());
        tenantRepository.save(tenant);
    }

    // ---------------------------------------------------------------- engines

    /** Per-engine configured state + model + why not, for the UI. Never fakes. */
    public List<Map<String, Object>> engineStatus(Tenant tenant) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String engine : AUTO_ENGINES) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("engine", engine);
            row.put("configured", configured(tenant, engine));
            row.put("model", modelOf(engine));
            row.put("kind", "YOUCOM".equals(engine) ? "search" : "ai-answer");
            row.put("note", configured(tenant, engine)
                    ? ("YOUCOM".equals(engine) ? YOUCOM_CREDITS_NOTE : "")
                    : notConfiguredNote(tenant, engine));
            out.add(row);
        }
        return out;
    }

    boolean configured(Tenant tenant, String engine) {
        if (appProperties != null && appProperties.getMockAi().isEnabled()) {
            return false;
        }
        if ("PERPLEXITY".equals(engine)) {
            return notBlank(perplexityProperties.getApiKey());
        }
        if ("YOUCOM".equals(engine)) {
            return notBlank(youComProperties.getApiKey());
        }
        String provider = "CHATGPT".equals(engine) ? "openai" : "gemini";
        if (LlmChatService.isByok(tenant)) {
            return companyModelKeyService != null && tenant.getId() != null
                    && companyModelKeyService.has(tenant.getId(), provider);
        }
        return "openai".equals(provider)
                ? notBlank(openAiProperties.getApiKey())
                : notBlank(geminiProperties.getApiKey());
    }

    private String notConfiguredNote(Tenant tenant, String engine) {
        if ("PERPLEXITY".equals(engine)) {
            return "Set PERPLEXITY_API_KEY in the server .env to enable Perplexity checks.";
        }
        if ("YOUCOM".equals(engine)) {
            return "Not configured: set YOU_COM_API_KEY in the server .env to enable You.com search evidence. "
                    + YOUCOM_CREDITS_NOTE + " Perplexity and the other GEO engines keep running without it.";
        }
        String provider = "CHATGPT".equals(engine) ? "openai" : "gemini";
        if (LlmChatService.isByok(tenant)) {
            return "BYOK mode: add a " + provider + " key in AI Engine Hub.";
        }
        return "Set " + ("openai".equals(provider) ? "OPENAI_API_KEY" : "GEMINI_API_KEY")
                + " in the server .env (Smart Routing).";
    }

    String modelOf(String engine) {
        if ("CHATGPT".equals(engine)) {
            return blankDefault(openAiProperties.getChatModel(), "gpt-4o-mini");
        }
        if ("GEMINI".equals(engine)) {
            return blankDefault(geminiProperties.getModel(), "gemini-3.8-flash");
        }
        if ("YOUCOM".equals(engine)) {
            return "you.com search (MY)";
        }
        return blankDefault(perplexityProperties.getModel(), "sonar");
    }

    /** Rough per-run estimate so the owner sees cost before pressing Run. */
    public Map<String, Object> estimate(Tenant tenant) {
        int queryCount = queries(tenant).size();
        int engines = 0;
        double rm = 0;
        for (String engine : AUTO_ENGINES) {
            if (!configured(tenant, engine)) {
                continue;
            }
            engines++;
            // ~800 tokens/call: gpt-4o-mini / gemini-flash ≈ RM0.005, sonar ≈ RM0.03;
            // You.com search is per call (US$5/1,000 list), cached weekly per query.
            rm += queryCount * ("PERPLEXITY".equals(engine) ? 0.03
                    : "YOUCOM".equals(engine) ? youComCostRm() : 0.005);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("queries", queryCount);
        out.put("engines", engines);
        out.put("calls", queryCount * engines);
        out.put("estTokens", queryCount * engines * 800);
        out.put("estCostRm", Math.round(rm * 100.0) / 100.0);
        return out;
    }

    // ---------------------------------------------------------------- running

    /** Manual Run now: owner/admin gate is in the controller; rate limit here. */
    public Map<String, Object> runNow(Tenant tenant) {
        return runNow(tenant, false);
    }

    /**
     * Manual Run now. Once a day by default to control cost; owner/admin may
     * force a re-run (UI confirms with the estimated cost first), e.g. after
     * fixing an engine key.
     */
    public Map<String, Object> runNow(Tenant tenant, boolean force) {
        checkManualRateLimit(tenant, force);
        return run(tenant, force);
    }

    private void checkManualRateLimit(Tenant tenant, boolean force) {
        Instant last = tenant.getGeoLastAutoRunAt();
        if (!force && last != null
                && Duration.between(last, Instant.now()).compareTo(MANUAL_MIN_INTERVAL) < 0) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a")
                    .withZone(ZoneId.of("Asia/Kuala_Lumpur"));
            throw new IllegalArgumentException("Already ran today (last run " + fmt.format(last)
                    + " MYT) — next run available " + fmt.format(last.plus(MANUAL_MIN_INTERVAL))
                    + " MYT, or press Run checks now again and confirm to re-run now. "
                    + "Weekly auto run continues.");
        }
    }

    /**
     * Start a manual run in the background and return immediately. A second
     * click while one is running returns the same running state instead of
     * starting (and paying for) a duplicate run.
     */
    public Map<String, Object> startRunNow(Tenant tenant, boolean force) {
        RunState existing = runStates.get(tenant.getId());
        if (existing != null && "running".equals(existing.status) && !isStale(existing)) {
            return runStateMap(existing, true);
        }
        checkManualRateLimit(tenant, force);
        RunState state = new RunState();
        RunState raced = runStates.putIfAbsent(tenant.getId(), state);
        if (raced != null && raced != state) {
            if ("running".equals(raced.status) && !isStale(raced)) {
                return runStateMap(raced, true);
            }
            if (!runStates.replace(tenant.getId(), raced, state)) {
                return runStateMap(runStates.get(tenant.getId()), true);
            }
        }
        final Long tenantId = tenant.getId();
        runExecutor.submit(() -> {
            try {
                Tenant fresh = tenantRepository.findById(tenantId).orElse(tenant);
                state.result = run(fresh, force);
                state.status = "completed";
            } catch (Exception e) {
                log.warn("GEO background run failed for tenant {}: {}", tenant.getCode(),
                        e.getClass().getSimpleName());
                state.message = "The checks could not finish. Your previous results are unchanged — please try again.";
                state.status = "failed";
            } finally {
                state.finishedAt = Instant.now();
            }
        });
        return runStateMap(state, false);
    }

    /** Current/last background run state for polling. Idle when never run here. */
    public Map<String, Object> runStatus(Tenant tenant) {
        RunState state = tenant == null || tenant.getId() == null ? null : runStates.get(tenant.getId());
        if (state == null) {
            Map<String, Object> idle = new LinkedHashMap<String, Object>();
            idle.put("status", "idle");
            idle.put("alreadyRunning", false);
            return idle;
        }
        if ("running".equals(state.status) && isStale(state)) {
            state.message = "The checks took too long and were stopped. Your previous results are unchanged — please try again.";
            state.status = "failed";
            state.finishedAt = Instant.now();
        }
        return runStateMap(state, false);
    }

    public boolean isRunActive(Tenant tenant) {
        RunState state = tenant == null || tenant.getId() == null ? null : runStates.get(tenant.getId());
        return state != null && "running".equals(state.status) && !isStale(state);
    }

    private boolean isStale(RunState state) {
        return state.startedAt != null
                && Duration.between(state.startedAt, Instant.now()).compareTo(Duration.ofMinutes(30)) > 0;
    }

    private Map<String, Object> runStateMap(RunState state, boolean alreadyRunning) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", state.status);
        out.put("alreadyRunning", alreadyRunning);
        out.put("startedAt", state.startedAt == null ? null : state.startedAt.toString());
        out.put("finishedAt", state.finishedAt == null ? null : state.finishedAt.toString());
        if (state.result != null) {
            out.put("result", state.result);
        }
        if (state.message != null) {
            out.put("message", state.message);
        }
        return out;
    }

    /** Weekly run for opted-in companies only. Monday midnight KL (00:06, staggered after Social/GSC/GBP). */
    @Scheduled(cron = "0 6 0 * * MON", zone = "Asia/Kuala_Lumpur")
    public void weeklyRun() {
        for (Tenant tenant : tenantRepository.findByGeoAutoEnabledTrue()) {
            Instant last = tenant.getGeoLastAutoRunAt();
            if (last != null && Duration.between(last, Instant.now()).compareTo(WEEKLY_MIN_INTERVAL) < 0) {
                continue;
            }
            if (isRunActive(tenant)) {
                continue;
            }
            try {
                run(tenant);
            } catch (Exception e) {
                log.warn("GEO weekly run failed for tenant {}: {}", tenant.getCode(), e.getClass().getSimpleName());
            }
        }
    }

    /**
     * One run: every tracked query × every configured engine. Partial engine
     * failure keeps the checks that succeeded and names the failure.
     */
    public Map<String, Object> run(Tenant tenant) {
        return run(tenant, false);
    }

    public Map<String, Object> run(Tenant tenant, boolean force) {
        List<String> queries = queries(tenant);
        List<String> failures = new ArrayList<String>();
        int recorded = 0;
        int mentioned = 0;
        int cited = 0;
        int tokens = 0;
        int cached = 0;
        double costRm = 0;
        for (String engine : AUTO_ENGINES) {
            if (!configured(tenant, engine)) {
                continue;
            }
            for (String query : queries) {
                try {
                    if ("YOUCOM".equals(engine) && !force) {
                        GeoCheck hit = cachedYouCom(tenant, query);
                        if (hit != null) {
                            // Weekly cache: reuse the recorded evidence, no new
                            // API call, no duplicate history row.
                            cached++;
                            if (hit.isMentioned()) mentioned++;
                            if (hit.isCited()) cited++;
                            continue;
                        }
                    }
                    EngineAnswer answer = ask(tenant, engine, query);
                    if (answer == null || answer.error != null) {
                        failures.add(engine + ": " + (answer == null ? "no answer" : answer.error));
                        continue;
                    }
                    GeoCheck check = new GeoCheck();
                    check.setTenantId(tenant.getId());
                    check.setEngine(engine);
                    check.setQuery(query);
                    check.setSource("AUTO");
                    check.setModel(modelOf(engine));
                    check.setMentioned(isMentioned(tenant, answer.text));
                    check.setCited(isCited(tenant, answer.text));
                    check.setPosition(positionOf(tenant, answer.text));
                    check.setSourceUrl(check.isCited() ? websiteOf(tenant) : null);
                    check.setExcerpt(clip(answer.text, 500));
                    check.setTokens(answer.tokens > 0 ? answer.tokens : null);
                    check.setCompetitors(answer.competitors);
                    check.setCostRm(answer.costRm > 0 ? answer.costRm : null);
                    check.setCached(Boolean.FALSE);
                    check.setCheckedAt(Instant.now());
                    geoCheckRepository.save(check);
                    recorded++;
                    tokens += Math.max(0, answer.tokens);
                    costRm += Math.max(0, answer.costRm);
                    if (check.isMentioned()) mentioned++;
                    if (check.isCited()) cited++;
                } catch (Exception e) {
                    failures.add(engine + ": " + e.getClass().getSimpleName());
                }
            }
        }
        if (recorded > 0) {
            tenant.setGeoLastAutoRunAt(Instant.now());
        }
        // Same engine failing every query is one failure, not five copies.
        failures = new ArrayList<String>(new LinkedHashSet<String>(failures));
        tenant.setGeoLastAutoError(failures.isEmpty() ? null
                : clip("Some GEO checks failed (" + failures.get(0) + ")"
                        + (recorded > 0 || cached > 0
                                ? " — fallback: the other GEO engines' results were still recorded."
                                : " — nothing was recorded."), 900));
        tenantRepository.save(tenant);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("recorded", recorded);
        out.put("mentioned", mentioned);
        out.put("cited", cited);
        out.put("tokens", tokens);
        out.put("cached", cached);
        out.put("estCostRm", Math.round(costRm * 10000.0) / 10000.0);
        out.put("failures", failures);
        out.put("lastAutoRunAt", tenant.getGeoLastAutoRunAt() == null ? null : tenant.getGeoLastAutoRunAt().toString());
        out.put("error", tenant.getGeoLastAutoError());
        return out;
    }

    static class EngineAnswer {
        String text;
        int tokens;
        String error;
        String competitors;
        double costRm;
    }

    private GeoCheck cachedYouCom(Tenant tenant, String query) {
        try {
            return geoCheckRepository
                    .findFirstByTenantIdAndEngineAndQueryIgnoreCaseAndCheckedAtAfterOrderByCheckedAtDesc(
                            tenant.getId(), "YOUCOM", query, Instant.now().minus(YOUCOM_CACHE_TTL));
        } catch (RuntimeException e) {
            return null;
        }
    }

    double youComCostRm() {
        double cost = youComProperties.getCostRmPerCall();
        return cost > 0 ? cost : 0.022d;
    }

    EngineAnswer ask(Tenant tenant, String engine, String query) {
        EngineAnswer out = new EngineAnswer();
        if ("PERPLEXITY".equals(engine)) {
            return askPerplexity(query);
        }
        if ("YOUCOM".equals(engine)) {
            return askYouCom(tenant, query);
        }
        String provider = "CHATGPT".equals(engine) ? "openai" : "gemini";
        OpenAiClientService.LlmResult result = llmChatService.chat(tenant, SYSTEM_PROMPT, query, provider);
        if (result == null || result.isError() || !notBlank(result.getContent())
                || result.getContent().contains("temporarily unavailable")
                || result.getContent().contains("chat failed")) {
            out.error = result == null ? "no answer" : clip(result.getContent(), 160);
            return out;
        }
        out.text = result.getContent();
        out.tokens = result.getTokens();
        return out;
    }

    /**
     * Perplexity Agent API (Sonar chat completions ended 2026-09-27, which
     * is why new-platform keys got 403 Forbidden on /chat/completions).
     * POST {PERPLEXITY_BASE_URL}/v1/agent with effort + web_search tool;
     * legacy sonar model names map to effort, a model id containing "/"
     * is sent as model. Answer from output_text / output message items,
     * source URLs from search_results items (cited-detection), legacy
     * choices/citations still parsed if a base-url override returns them.
     */
    private EngineAnswer askPerplexity(String query) {
        try {
            return perplexityCall(perplexityEndpoint(), agentBody(query));
        } catch (HttpStatusCodeException agentError) {
            int status = agentError.getRawStatusCode();
            if (status != 401 && status != 402 && status != 403) {
                EngineAnswer out = new EngineAnswer();
                out.error = perplexityHttpError(status, agentError.getStatusText(),
                        agentError.getResponseBodyAsString());
                return out;
            }
            // Agent API entitlement is per-project purchased credits; a key
            // from a project holding only sign-up credit gets 403 here even
            // when another project was topped up. Synchronous legacy Sonar
            // is reformulated server-side and may still answer, so try it
            // before failing the check.
            try {
                return perplexityCall(perplexityLegacyEndpoint(), legacySonarBody(query));
            } catch (HttpStatusCodeException legacyError) {
                EngineAnswer out = new EngineAnswer();
                out.error = perplexityBothFailed(agentError, legacyError);
                return out;
            } catch (Exception e) {
                EngineAnswer out = new EngineAnswer();
                out.error = perplexityHttpError(status, agentError.getStatusText(),
                        agentError.getResponseBodyAsString());
                return out;
            }
        } catch (Exception e) {
            EngineAnswer out = new EngineAnswer();
            out.error = "Perplexity call failed (" + e.getClass().getSimpleName() + ").";
            return out;
        }
    }

    private ObjectNode agentBody(String query) {
        ObjectNode body = objectMapper.createObjectNode();
        String model = modelOf("PERPLEXITY");
        if (model.contains("/")) {
            body.put("model", model);
        } else {
            body.put("effort", perplexityEffort(model));
        }
        body.put("instructions", SYSTEM_PROMPT);
        body.put("input", query);
        body.putArray("tools").addObject().put("type", "web_search");
        return body;
    }

    private ObjectNode legacySonarBody(String query) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", legacySonarModel(modelOf("PERPLEXITY")));
        com.fasterxml.jackson.databind.node.ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", SYSTEM_PROMPT);
        messages.addObject().put("role", "user").put("content", query);
        return body;
    }

    /** Agent effort/vendor ids back to a legacy Sonar model id. */
    static String legacySonarModel(String model) {
        String m = model == null ? "" : model.trim().toLowerCase(Locale.ROOT);
        if (m.contains("/")) {
            m = m.substring(m.lastIndexOf('/') + 1);
        }
        return m.startsWith("sonar") ? m : "sonar";
    }

    private EngineAnswer perplexityCall(String url, ObjectNode body) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(perplexityProperties.getApiKey().trim());
        ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST,
                new HttpEntity<String>(body.toString(), headers), String.class);
        JsonNode root = objectMapper.readTree(response.getBody());
        EngineAnswer out = new EngineAnswer();
        String text = perplexityText(root);
        if (!notBlank(text)) {
            out.error = "Perplexity returned no text.";
            return out;
        }
        out.text = text;
        JsonNode usage = root.path("usage");
        out.tokens = usage.path("total_tokens").asInt(0);
        if (out.tokens == 0) {
            out.tokens = usage.path("input_tokens").asInt(0) + usage.path("output_tokens").asInt(0);
        }
        return out;
    }

    String perplexityLegacyEndpoint() {
        String base = blankDefault(perplexityProperties.getBaseUrl(), "https://api.perplexity.ai");
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/v1/agent")) {
            base = base.substring(0, base.length() - "/v1/agent".length());
        } else if (base.endsWith("/v1/responses")) {
            base = base.substring(0, base.length() - "/v1/responses".length());
        } else if (base.endsWith("/v1")) {
            base = base.substring(0, base.length() - 3);
        }
        return base + "/chat/completions";
    }

    /** Last 4 chars of the server key only, so it can be matched in the console. */
    String perplexityKeyHint() {
        String key = perplexityProperties.getApiKey() == null ? "" : perplexityProperties.getApiKey().trim();
        return key.length() >= 4 ? "…" + key.substring(key.length() - 4) : "…";
    }

    String perplexityBothFailed(HttpStatusCodeException agent, HttpStatusCodeException legacy) {
        StringBuilder sb = new StringBuilder("Perplexity Agent API HTTP ")
                .append(agent.getRawStatusCode());
        String detail = providerDetail(agent.getResponseBodyAsString());
        if (notBlank(detail)) {
            sb.append(": ").append(detail);
        }
        sb.append(" Legacy Sonar fallback HTTP ").append(legacy.getRawStatusCode());
        String legacyDetail = providerDetail(legacy.getResponseBodyAsString());
        if (notBlank(legacyDetail)) {
            sb.append(": ").append(legacyDetail);
        }
        sb.append(" Credits belong to a project: the server key (ends ")
                .append(perplexityKeyHint())
                .append(") must be generated in the same console.perplexity.ai project that holds "
                        + "the purchased credits. If credits were bought in another project, generate "
                        + "a key there, update PERPLEXITY_API_KEY in the server .env, recreate the "
                        + "container, then Run again.");
        return clip(sb.toString(), 640);
    }

    String perplexityEndpoint() {
        String base = blankDefault(perplexityProperties.getBaseUrl(), "https://api.perplexity.ai");
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/v1/agent") || base.endsWith("/v1/responses")) {
            return base;
        }
        return base.endsWith("/v1") ? base + "/agent" : base + "/v1/agent";
    }

    /** sonar -> fast, sonar-pro -> low (Perplexity migration mapping); effort names pass through. */
    static String perplexityEffort(String model) {
        String m = model == null ? "" : model.trim().toLowerCase(Locale.ROOT);
        if (Arrays.asList("fast", "low", "medium", "high", "xhigh", "ultra").contains(m)) {
            return m;
        }
        return m.contains("pro") || m.contains("reasoning") ? "low" : "fast";
    }

    /** Agent API output_text/output items + search_results URLs; legacy Sonar shape as fallback. */
    String perplexityText(JsonNode root) {
        StringBuilder sb = new StringBuilder();
        String outputText = root.path("output_text").asText("");
        if (notBlank(outputText)) {
            sb.append(outputText);
        }
        JsonNode output = root.path("output");
        if (output.isArray()) {
            for (JsonNode item : output) {
                String type = item.path("type").asText("");
                if ("search_results".equals(type)) {
                    for (JsonNode r : item.path("results")) {
                        String url = r.path("url").asText("");
                        if (notBlank(url)) {
                            sb.append("\n").append(url);
                        }
                    }
                } else if (sb.length() == 0 && "message".equals(type)) {
                    for (JsonNode part : item.path("content")) {
                        String t = part.path("text").asText("");
                        if (notBlank(t)) {
                            sb.append(t);
                        }
                    }
                }
            }
        }
        if (sb.length() == 0) {
            sb.append(root.path("choices").path(0).path("message").path("content").asText(""));
            JsonNode citations = root.path("citations");
            if (citations.isArray()) {
                for (JsonNode c : citations) {
                    sb.append("\n").append(c.asText(""));
                }
            }
            JsonNode searchResults = root.path("search_results");
            if (searchResults.isArray()) {
                for (JsonNode r : searchResults) {
                    String url = r.path("url").asText("");
                    if (notBlank(url)) {
                        sb.append("\n").append(url);
                    }
                }
            }
        }
        return sb.toString().trim();
    }

    /**
     * Actionable provider error: HTTP status + sanitized provider detail,
     * never the key. 401/403 on the new platform usually means the key's
     * project has no Agent API access or only sign-up credit (which does
     * not unlock Agent API) — purchased credits are required.
     */
    String perplexityHttpError(int status, String statusText, String responseBody) {
        String detail = providerDetail(responseBody);
        StringBuilder sb = new StringBuilder("Perplexity rejected the request (HTTP ")
                .append(status).append(" ").append(blankDefault(statusText, "")).append(")");
        if (notBlank(detail)) {
            sb.append(": ").append(detail);
        }
        if (status == 401 || status == 403) {
            sb.append(" — check the key's project/API access and purchased credits at "
                    + "console.perplexity.ai (sign-up credit alone may not unlock the Agent API), then Run again.");
        } else if (status == 402) {
            sb.append(" — buy API credits at console.perplexity.ai, then Run again.");
        } else {
            sb.append(" — then Run again; if it repeats, check console.perplexity.ai.");
        }
        return clip(sb.toString(), 430);
    }

    /** Provider error message only (error.message / message / detail), key-shaped text stripped. */
    String providerDetail(String responseBody) {
        if (!notBlank(responseBody)) {
            return null;
        }
        String detail = null;
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            detail = root.path("error").path("message").asText("");
            if (!notBlank(detail)) detail = root.path("message").asText("");
            if (!notBlank(detail)) detail = root.path("detail").asText("");
            if (!notBlank(detail) && root.path("error").isTextual()) {
                detail = root.path("error").asText("");
            }
        } catch (Exception ignored) {
            detail = null;
        }
        if (!notBlank(detail)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            String code = root.path("error").path("code").asText("");
            if (!notBlank(code)) code = root.path("error").path("type").asText("");
            if (notBlank(code) && !detail.contains(code)) {
                detail = detail + " [" + code + "]";
            }
        } catch (Exception ignored) {
        }
        String clean = detail.replaceAll("(?i)(pplx|ydc)-[A-Za-z0-9_\\-]+", "[key]")
                .replaceAll("\\s+", " ").trim();
        return clip(clean, 180);
    }


    /**
     * You.com Web Search API: POST {YOU_COM_BASE_URL}/v1/search, key in the
     * X-API-Key header, Malaysia targeting (country=MY). Ranked web results
     * (results.web: url/title/description/snippets) become GEO evidence:
     * mention = business name/domain in a result, cited = own domain ranked,
     * position = result rank, competitors = other ranked domains.
     */
    private EngineAnswer askYouCom(Tenant tenant, String query) {
        EngineAnswer out = new EngineAnswer();
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("query", query);
            body.put("count", 10);
            body.put("country", "MY");
            body.put("language", "EN");
            body.put("safesearch", "moderate");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-API-Key", youComProperties.getApiKey().trim());
            ResponseEntity<String> response = restTemplate.exchange(
                    youComEndpoint(), HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers), String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            String text = youComText(root);
            if (!notBlank(text)) {
                out.error = "You.com returned no results.";
                return out;
            }
            out.text = text;
            out.competitors = youComCompetitors(tenant, root);
            // Search has no token usage: estimate from evidence text, meter cost per call.
            out.tokens = Math.max(1, text.length() / 4);
            out.costRm = youComCostRm();
            return out;
        } catch (HttpStatusCodeException e) {
            out.error = youComHttpError(e.getRawStatusCode(), e.getStatusText(),
                    e.getResponseBodyAsString());
            return out;
        } catch (Exception e) {
            out.error = "You.com call failed (" + e.getClass().getSimpleName() + ").";
            return out;
        }
    }

    String youComEndpoint() {
        String base = blankDefault(youComProperties.getBaseUrl(), "https://ydc-index.io");
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/v1/search")) {
            return base;
        }
        return base.endsWith("/v1") ? base + "/search" : base + "/v1/search";
    }

    /** Ranked results as a numbered list so mention/citation/rank detection is shared. */
    String youComText(JsonNode root) {
        StringBuilder sb = new StringBuilder();
        JsonNode web = root.path("results").path("web");
        if (web.isArray()) {
            int rank = 0;
            for (JsonNode r : web) {
                rank++;
                String url = r.path("url").asText("");
                String title = r.path("title").asText("");
                if (!notBlank(url) && !notBlank(title)) {
                    continue;
                }
                sb.append(rank).append(". ").append(title);
                if (notBlank(url)) {
                    sb.append(" - ").append(url);
                }
                String desc = r.path("description").asText("");
                if (notBlank(desc)) {
                    sb.append("\n").append(clip(desc, 200));
                }
                JsonNode snippets = r.path("snippets");
                if (snippets.isArray() && snippets.size() > 0) {
                    sb.append("\n").append(clip(snippets.get(0).asText(""), 200));
                }
                sb.append("\n");
            }
        }
        return sb.toString().trim();
    }

    /** Other ranked domains (own domain excluded), "rank:domain", top 5, deduped. */
    String youComCompetitors(Tenant tenant, JsonNode root) {
        String own = domainOf(websiteOf(tenant));
        List<String> out = new ArrayList<String>();
        Set<String> seen = new LinkedHashSet<String>();
        JsonNode web = root.path("results").path("web");
        if (web.isArray()) {
            int rank = 0;
            for (JsonNode r : web) {
                rank++;
                String domain = domainOf(r.path("url").asText(""));
                if (domain == null || domain.equals(own) || !seen.add(domain)) {
                    continue;
                }
                out.add(rank + ":" + domain);
                if (out.size() >= 5) {
                    break;
                }
            }
        }
        return out.isEmpty() ? null : String.join(",", out);
    }

    String youComHttpError(int status, String statusText, String responseBody) {
        String detail = providerDetail(responseBody);
        StringBuilder sb = new StringBuilder("You.com rejected the request (HTTP ")
                .append(status).append(" ").append(blankDefault(statusText, "")).append(")");
        if (notBlank(detail)) {
            sb.append(": ").append(detail);
        }
        if (status == 401 || status == 403) {
            sb.append(" - check YOU_COM_API_KEY in the server .env and the key at you.com/platform, then Run again.");
        } else if (status == 402) {
            sb.append(" - You.com credits are used up or expired (free credits expire 60-90 days after signup); "
                    + "top up at you.com/platform, then Run again.");
        } else {
            sb.append(" - then Run again; if it repeats, check you.com/platform.");
        }
        return clip(sb.toString(), 430);
    }

    // ------------------------------------------------------------- detection

    /** Name variants worth matching: full name, name minus legal suffix, domain root. */
    static List<String> aliases(Tenant tenant) {
        Set<String> out = new LinkedHashSet<String>();
        String name = tenant == null ? null : tenant.getName();
        if (notBlank(name)) {
            out.add(normalize(name));
            String stripped = name.replaceAll("(?i)\\b(sdn\\.?\\s*bhd\\.?|berhad|plt|llp|inc\\.?|ltd\\.?|enterprise|holdings?)\\b", "")
                    .replaceAll("\\s+", " ").trim();
            if (stripped.length() >= 3) {
                out.add(normalize(stripped));
            }
        }
        String domain = domainOf(websiteOf(tenant));
        if (domain != null) {
            String root = domain.split("\\.")[0];
            if (root.length() >= 3) {
                out.add(normalize(root));
            }
        }
        out.remove("");
        return new ArrayList<String>(out);
    }

    static boolean isMentioned(Tenant tenant, String answer) {
        if (!notBlank(answer)) {
            return false;
        }
        String text = normalize(answer);
        for (String alias : aliases(tenant)) {
            if (!alias.isEmpty() && text.contains(alias)) {
                return true;
            }
        }
        return false;
    }

    static boolean isCited(Tenant tenant, String answer) {
        String domain = domainOf(websiteOf(tenant));
        return domain != null && notBlank(answer)
                && answer.toLowerCase(Locale.ROOT).contains(domain);
    }

    /** Rank among numbered/bulleted list items when the business is in one. */
    static Integer positionOf(Tenant tenant, String answer) {
        if (!notBlank(answer) || !isMentioned(tenant, answer)) {
            return null;
        }
        Pattern item = Pattern.compile("^\\s*(?:\\d{1,2}[.)]|[-*•])\\s+(.*)$");
        int rank = 0;
        for (String line : answer.split("\\r?\\n")) {
            Matcher m = item.matcher(line);
            if (!m.matches()) {
                continue;
            }
            rank++;
            String text = normalize(m.group(1));
            for (String alias : aliases(tenant)) {
                if (!alias.isEmpty() && text.contains(alias)) {
                    return rank;
                }
            }
        }
        return null;
    }

    static String websiteOf(Tenant tenant) {
        if (tenant == null) {
            return null;
        }
        if (notBlank(tenant.getBusinessWebsite())) {
            return tenant.getBusinessWebsite().trim();
        }
        return notBlank(tenant.getGscProperty()) ? tenant.getGscProperty().trim() : null;
    }

    static String domainOf(String url) {
        if (!notBlank(url)) {
            return null;
        }
        String host = url.trim().toLowerCase(Locale.ROOT)
                .replaceFirst("^https?://", "")
                .replaceFirst("^sc-domain:", "")
                .split("/")[0]
                .replaceFirst("^www\\.", "");
        return host.contains(".") ? host : null;
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String blankDefault(String value, String fallback) {
        return notBlank(value) ? value.trim() : fallback;
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        return v.length() > max ? v.substring(0, max) : v;
    }
}
