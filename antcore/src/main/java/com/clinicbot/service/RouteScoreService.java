package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.RouteExample;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.PgVectorSql;
import com.clinicbot.repository.RouteExampleRepository;
import com.clinicbot.repository.RouteScoreRepository;
import com.clinicbot.util.VectorUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Turns staff thumbs on bot replies into what the router learns from.
 *
 * One thumb feeds two records, both shared by every company in the same industry:
 * a good/bad count for the model under the routing rule the message fell under, and
 * an example of the question's embedding so later similar questions can be matched.
 * The router reads both through bookFor and never writes them.
 */
@Service
public class RouteScoreService implements CommandLineRunner {

    public static final String UP = "up";
    public static final String DOWN = "down";
    /** Thumb fault is the model — moves industry win-rate and similar-question scores. */
    public static final String REASON_MODEL = "model";
    /** Thumb fault is knowledge/RAG — kept on the message, does not move model route scores. */
    public static final String REASON_KNOWLEDGE = "knowledge";

    private static final int LOAD_PAGE = 200;

    private static final Logger log = LoggerFactory.getLogger(RouteScoreService.class);

    private final RouteScoreRepository routeScoreRepository;
    private final RouteExampleRepository routeExampleRepository;
    private final ChatLogRepository chatLogRepository;
    private final OpenAiClientService openAiClientService;
    private final AtomicReference<RouteScoreBook> book = new AtomicReference<RouteScoreBook>(RouteScoreBook.EMPTY);
    private final RouteExamples examples = new RouteExamples();

    public RouteScoreService(RouteScoreRepository routeScoreRepository,
                             RouteExampleRepository routeExampleRepository,
                             ChatLogRepository chatLogRepository,
                             OpenAiClientService openAiClientService) {
        this.routeScoreRepository = routeScoreRepository;
        this.routeExampleRepository = routeExampleRepository;
        this.chatLogRepository = chatLogRepository;
        this.openAiClientService = openAiClientService;
    }

    @Override
    public void run(String... args) {
        refresh();
        loadExamples();
    }

    /** Industry and rule counts as last read from the table. Empty until the first read succeeds. */
    public RouteScoreBook book() {
        return book.get();
    }

    /**
     * Scores for one question: the industry and rule counts, with similar rated
     * past questions of the same industry laid over them.
     *
     * @param questionVector embedding of the customer's message. Null skips the similar-question step.
     */
    public RouteScoreBook bookFor(String industry, float[] questionVector) {
        RouteScoreBook base = book.get();
        if (questionVector == null || questionVector.length == 0) {
            return base;
        }
        return base.withSimilar(examples.similar(industry, questionVector));
    }

    /**
     * Re-reads the counts. Also runs on a timer so a rolled-back rating or a manual
     * edit of the table cannot leave the in-memory copy wrong for long.
     */
    @Scheduled(fixedDelay = 300000L, initialDelay = 300000L)
    public void refresh() {
        try {
            reload();
        } catch (RuntimeException ex) {
            log.warn("Could not read route scores, keeping the last copy: {}", ex.getMessage());
        }
    }

    /** True for a reply a model wrote under a known routing rule. Staff rows, cache hits, and failed calls are not. */
    public static boolean scorable(ChatLog reply) {
        return reply != null
                && !reply.isCacheHit()
                && !blank(reply.getReplyModel())
                && !blank(reply.getRouteStage());
    }

    /**
     * Staff stepped into a bot chat without handover already on — counts as a loss
     * against the latest score-eligible bot reply in that thread.
     */
    @Transactional
    public void recordStaffTakeover(Tenant tenant, String waUser) {
        recordAuto(tenant, waUser, false);
    }

    /**
     * Booking request reached the receptionist — counts as a win for the latest
     * score-eligible bot reply in that thread.
     */
    @Transactional
    public void recordBookingWin(Tenant tenant, String waUser) {
        recordAuto(tenant, waUser, true);
    }

    private void recordAuto(Tenant tenant, String waUser, boolean good) {
        if (tenant == null || tenant.getId() == null || blank(waUser)) {
            return;
        }
        ChatLog reply = latestScorable(tenant.getId(), waUser);
        if (reply == null) {
            return;
        }
        String industry = RouteScoreBook.industryKey(tenant.getIndustryTemplate());
        String model = reply.getReplyModel().trim().toLowerCase();
        String stage = reply.getRouteStage().trim().toUpperCase();
        routeScoreRepository.add(industry, stage, model, good ? 1 : 0, good ? 0 : 1);
        float[] vector = storeExample(reply, industry, model, good);
        reload();
        if (reply.getId() != null && vector != null) {
            examples.put(reply.getId().longValue(), industry, model, good, vector);
        }
    }

    private ChatLog latestScorable(Long tenantId, String waUser) {
        List<ChatLog> rows = chatLogRepository
                .findByTenantIdAndWaUserAndReplyModelIsNotNullAndCacheHitFalseOrderByIdDesc(
                        tenantId, waUser, PageRequest.of(0, 12));
        for (ChatLog row : rows) {
            if (scorable(row)) {
                return row;
            }
        }
        return null;
    }

    /**
     * Sets or clears the staff thumb on one bot reply of this company and moves the counts to match.
     * A changed thumb takes back the earlier count, so one reply is never counted twice.
     *
     * @param rating up, down, or empty to clear
     */
    @Transactional
    public ChatLog rate(Tenant tenant, Long chatLogId, String rating) {
        return rate(tenant, chatLogId, rating, null);
    }

    /**
     * Same as rate(tenant, id, rating), with an optional reason.
     *
     * @param ratingReason model (affects route scores), knowledge (message only), or empty.
     *                     Thumbs up always count as model. Thumbs down with knowledge do not
     *                     move route scores. Blank down reason defaults to knowledge when the
     *                     reply was low-confidence, otherwise model.
     */
    @Transactional
    public ChatLog rate(Tenant tenant, Long chatLogId, String rating, String ratingReason) {
        String wanted = rating == null ? "" : rating.trim().toLowerCase();
        if (!wanted.isEmpty() && !UP.equals(wanted) && !DOWN.equals(wanted)) {
            throw new IllegalArgumentException("Rating must be up or down.");
        }
        ChatLog reply = chatLogId == null ? null : chatLogRepository.findById(chatLogId).orElse(null);
        if (reply == null || tenant == null || tenant.getId() == null || !tenant.getId().equals(reply.getTenantId())) {
            throw new IllegalArgumentException("Message not found");
        }
        if (!scorable(reply)) {
            throw new IllegalArgumentException("Only a reply written by a model can be rated.");
        }
        String before = reply.getRating() == null ? "" : reply.getRating().trim().toLowerCase();
        String beforeReason = normalizeReason(reply.getRatingReason(), before, reply.isLowConfidence());
        String wantedReason = wanted.isEmpty() ? "" : normalizeReason(ratingReason, wanted, reply.isLowConfidence());
        if (before.equals(wanted) && beforeReason.equals(wantedReason)) {
            return reply;
        }
        String industry = RouteScoreBook.industryKey(tenant.getIndustryTemplate());
        String model = reply.getReplyModel().trim().toLowerCase();
        reply.setRating(wanted.isEmpty() ? null : wanted);
        reply.setRatingReason(wantedReason.isEmpty() ? null : wantedReason);
        ChatLog saved = chatLogRepository.save(reply);

        boolean scoredBefore = scoresRoute(before, beforeReason);
        boolean scoredWanted = scoresRoute(wanted, wantedReason);
        int good = (scoredWanted && UP.equals(wanted) ? 1 : 0) - (scoredBefore && UP.equals(before) ? 1 : 0);
        int bad = (scoredWanted && DOWN.equals(wanted) ? 1 : 0) - (scoredBefore && DOWN.equals(before) ? 1 : 0);
        if (good != 0 || bad != 0) {
            routeScoreRepository.add(industry, reply.getRouteStage().trim().toUpperCase(), model, good, bad);
        }

        float[] vector;
        if (!scoredWanted) {
            vector = dropExample(saved.getId());
        } else {
            vector = storeExample(saved, industry, model, UP.equals(wanted));
        }
        // Memory is updated only after every database write of this rating went through.
        reload();
        if (saved.getId() != null) {
            if (vector == null) {
                examples.remove(saved.getId().longValue());
            } else {
                examples.put(saved.getId().longValue(), industry, model, UP.equals(wanted), vector);
            }
        }
        return saved;
    }

    /** True when this thumb should change industry win-rate / similar-question routing. */
    static boolean scoresRoute(String rating, String reason) {
        if (UP.equals(rating)) {
            return true;
        }
        return DOWN.equals(rating) && REASON_MODEL.equals(reason);
    }

    /**
     * Normalizes the staff reason. Ups are always model. Downs must be model or knowledge;
     * blank down reason becomes knowledge when the reply had low confidence, else model.
     */
    static String normalizeReason(String reason, String rating, boolean lowConfidence) {
        if (rating == null || rating.isEmpty()) {
            return "";
        }
        if (UP.equals(rating)) {
            return REASON_MODEL;
        }
        String raw = reason == null ? "" : reason.trim().toLowerCase();
        if (REASON_MODEL.equals(raw) || REASON_KNOWLEDGE.equals(raw)) {
            return raw;
        }
        if (DOWN.equals(rating)) {
            return lowConfidence ? REASON_KNOWLEDGE : REASON_MODEL;
        }
        return "";
    }

    /** Removes the example of a reply whose thumb was cleared. Always returns null. */
    private float[] dropExample(Long chatLogId) {
        if (chatLogId != null && routeExampleRepository.existsById(chatLogId)) {
            routeExampleRepository.deleteById(chatLogId);
        }
        return null;
    }

    /**
     * Stores or updates the similar-question example of one rated reply.
     *
     * @return the question's embedding, or null when none could be made. The thumb
     *         and its count still stand in that case; only the example is missing.
     */
    private float[] storeExample(ChatLog reply, String industry, String model, boolean good) {
        Long id = reply.getId();
        if (id == null) {
            return null;
        }
        RouteExample example = routeExampleRepository.findById(id).orElse(null);
        float[] vector = example == null ? null : storedVector(example);
        if (vector == null) {
            vector = questionVector(reply.getQuestion());
            if (vector == null) {
                if (example != null) {
                    routeExampleRepository.delete(example);
                }
                return null;
            }
            if (example == null) {
                example = new RouteExample();
                example.setChatLogId(id);
            }
            example.setEmbeddingJson(VectorUtils.toJson(vector));
        }
        example.setIndustry(industry);
        example.setModel(model);
        example.setGood(good);
        routeExampleRepository.save(example);
        return vector;
    }

    /** Null when the stored embedding is missing or unreadable, so it is made again. */
    private static float[] storedVector(RouteExample example) {
        try {
            float[] vector = VectorUtils.fromJson(example.getEmbeddingJson());
            return vector.length == 0 ? null : vector;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * Embedding of the customer's message, or null when there is none worth keeping.
     * embed() answers with a short mock vector when the real call fails, and that
     * must not be stored as if it were a real embedding.
     */
    private float[] questionVector(String question) {
        if (blank(question)) {
            return null;
        }
        float[] vector = openAiClientService.embed(question);
        if (vector == null || vector.length == 0) {
            return null;
        }
        boolean mock = "MOCK".equals(openAiClientService.provider());
        return mock || vector.length == PgVectorSql.DIMENSIONS ? vector : null;
    }

    /**
     * Admin view of one industry and rule: written default, learned order, whether learning
     * is active, which order the bot uses, and when scores last changed.
     */
    public Map<String, Object> stageView(String industry, String stage, List<String> written) {
        List<String> defaultOrder = written == null ? Collections.<String>emptyList() : new ArrayList<String>(written);
        RouteScoreBook current = book.get();
        List<String> learnedOrder = current.order(industry, stage, defaultOrder);
        boolean learning = current.learningActive(industry, stage, defaultOrder);
        Instant last = current.lastUpdated(industry, stage);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("defaultOrder", defaultOrder);
        out.put("learnedOrder", learnedOrder);
        out.put("learningActive", Boolean.valueOf(learning));
        // Live pick uses Thompson; learnedOrder is the stable Beta-mean board.
        out.put("botUses", learning ? "learned" : "default");
        out.put("learnedRanking", "beta-mean");
        out.put("lastRearranged", last == null ? null : last.toString());
        out.put("minScored", Integer.valueOf(RouteScoreBook.MIN_SCORED));
        return out;
    }

    private void reload() {
        RouteScoreBook.Builder next = RouteScoreBook.builder();
        for (Object[] row : routeScoreRepository.counts()) {
            Instant updated = asInstant(row.length > 5 ? row[5] : null);
            next.put(String.valueOf(row[0]), String.valueOf(row[1]), String.valueOf(row[2]),
                    ((Number) row[3]).intValue(), ((Number) row[4]).intValue(), updated);
        }
        book.set(next.build());
    }

    private static Instant asInstant(Object value) {
        if (value instanceof Instant) {
            return (Instant) value;
        }
        if (value instanceof java.util.Date) {
            return ((java.util.Date) value).toInstant();
        }
        return null;
    }

    /**
     * Newest examples, read a page at a time and added oldest first so the newest are the ones kept.
     * Each page is reduced to its numbers before the next is read, so the embedding text is not all held at once.
     */
    private void loadExamples() {
        try {
            List<Object[]> newestFirst = new ArrayList<Object[]>();
            for (int page = 0; newestFirst.size() < RouteExamples.MAX_KEPT; page++) {
                List<RouteExample> rows = routeExampleRepository
                        .findAllByOrderByCreatedAtDescChatLogIdDesc(PageRequest.of(page, LOAD_PAGE));
                for (RouteExample row : rows) {
                    float[] vector = storedVector(row);
                    if (row.getChatLogId() != null && vector != null) {
                        newestFirst.add(new Object[] {row.getChatLogId(), row.getIndustry(), row.getModel(),
                                Boolean.valueOf(row.isGood()), vector});
                    }
                }
                if (rows.size() < LOAD_PAGE) {
                    break;
                }
            }
            Collections.reverse(newestFirst);
            for (Object[] row : newestFirst) {
                examples.put(((Long) row[0]).longValue(), (String) row[1], (String) row[2],
                        ((Boolean) row[3]).booleanValue(), (float[]) row[4]);
            }
        } catch (RuntimeException ex) {
            log.warn("Could not read rated example questions, similar-question routing starts empty: {}",
                    ex.getMessage());
        }
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
