package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.Lead;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Figures for one company's chatbot cards.
 * Knowledge and the WhatsApp number belong to the company. Every agent of that company shares them.
 * A conversation belongs to {@code lead.chatbotAgentId} when that is set (the inbox assign call).
 * When it is not set, the conversation belongs to the agent id on the latest chat row that has one.
 */
public final class AgentCardStats {

    /** Customer rows older than this are left out of the 30-day message and cache counts. */
    public static final int WINDOW_DAYS = 30;

    private AgentCardStats() {
    }

    /**
     * One card.
     * Unanswered is the number of this agent's conversations whose latest customer
     * chat row has a blank answer and no later staff reply. A customer row has a
     * question that is not [staff] or [promo]. A staff row has question [staff]
     * or an answer that starts with [staff]. A [promo] row does not answer the customer.
     */
    public static final class Card {
        private final long unanswered;
        private final long messages;
        private final long messages30d;
        private final long cacheHits;
        private final long cacheHits30d;
        private final int cacheHitRate;
        private final long knowledge;
        private final int channelCount;
        private final String channelNumber;
        private final String channelLabel;
        private final boolean channelShared;
        private final boolean live;

        private Card(long unanswered, long messages, long messages30d, long cacheHits, long cacheHits30d,
                     int cacheHitRate, long knowledge, int channelCount, String channelNumber,
                     String channelLabel, boolean channelShared, boolean live) {
            this.unanswered = unanswered;
            this.messages = messages;
            this.messages30d = messages30d;
            this.cacheHits = cacheHits;
            this.cacheHits30d = cacheHits30d;
            this.cacheHitRate = cacheHitRate;
            this.knowledge = knowledge;
            this.channelCount = channelCount;
            this.channelNumber = channelNumber;
            this.channelLabel = channelLabel;
            this.channelShared = channelShared;
            this.live = live;
        }

        public long getUnanswered() { return unanswered; }
        public long getMessages() { return messages; }
        public long getMessages30d() { return messages30d; }
        public long getCacheHits() { return cacheHits; }
        public long getCacheHits30d() { return cacheHits30d; }
        /** Whole percent of this agent's chat rows that were cache hits. */
        public int getCacheHitRate() { return cacheHitRate; }
        public long getKnowledge() { return knowledge; }
        public int getChannelCount() { return channelCount; }
        public String getChannelNumber() { return channelNumber; }
        public String getChannelLabel() { return channelLabel; }
        public boolean isChannelShared() { return channelShared; }
        public boolean isLive() { return live; }
    }

    public static Map<Long, Card> summarize(List<ChatbotAgent> agents, List<Lead> leads, List<ChatLog> logs,
                                            long knowledgeChunks, String phoneNumberId, String connectedNumber,
                                            String facebookLabel, Instant now) {
        Instant clock = now == null ? Instant.now() : now;
        Instant cutoff = clock.minus(WINDOW_DAYS, ChronoUnit.DAYS);
        String whatsapp = whatsappNumber(phoneNumberId, connectedNumber);
        boolean shared = !whatsapp.isEmpty();
        String facebook = facebookLabel == null ? "" : facebookLabel.trim();
        Set<Long> agentIds = new LinkedHashSet<Long>();
        if (agents != null) {
            for (int i = 0; i < agents.size(); i++) {
                ChatbotAgent agent = agents.get(i);
                if (agent != null && agent.getId() != null) {
                    agentIds.add(agent.getId());
                }
            }
        }
        Map<String, Lead> leadsByUser = new LinkedHashMap<String, Lead>();
        if (leads != null) {
            for (int i = 0; i < leads.size(); i++) {
                Lead lead = leads.get(i);
                if (lead == null || blank(lead.getWaUser()) || leadsByUser.containsKey(lead.getWaUser())) {
                    continue;
                }
                leadsByUser.put(lead.getWaUser(), lead);
            }
        }
        List<ChatLog> ordered = new ArrayList<ChatLog>();
        if (logs != null) {
            for (int i = 0; i < logs.size(); i++) {
                if (logs.get(i) != null) {
                    ordered.add(logs.get(i));
                }
            }
        }
        Collections.sort(ordered, new Comparator<ChatLog>() {
            @Override
            public int compare(ChatLog left, ChatLog right) {
                int byTime = compareTime(left.getCreatedAt(), right.getCreatedAt());
                if (byTime != 0) {
                    return byTime;
                }
                return compareLong(left.getId(), right.getId());
            }
        });
        Map<String, List<ChatLog>> byUser = new LinkedHashMap<String, List<ChatLog>>();
        for (int i = 0; i < ordered.size(); i++) {
            ChatLog log = ordered.get(i);
            if (blank(log.getWaUser())) {
                continue;
            }
            List<ChatLog> rows = byUser.get(log.getWaUser());
            if (rows == null) {
                rows = new ArrayList<ChatLog>();
                byUser.put(log.getWaUser(), rows);
            }
            rows.add(log);
        }
        Set<String> users = new LinkedHashSet<String>();
        users.addAll(leadsByUser.keySet());
        users.addAll(byUser.keySet());
        Map<Long, Tally> tallies = new LinkedHashMap<Long, Tally>();
        for (Long agentId : agentIds) {
            tallies.put(agentId, new Tally());
        }
        for (String user : users) {
            Lead lead = leadsByUser.get(user);
            List<ChatLog> rows = byUser.containsKey(user) ? byUser.get(user) : Collections.<ChatLog>emptyList();
            Long owner = ownerOf(lead, rows, agentIds);
            if (owner == null) {
                continue;
            }
            Tally tally = tallies.get(owner);
            if (tally == null) {
                continue;
            }
            if (lead != null) {
                String channel = channelKey(lead.getChannel());
                if ("facebook".equals(channel)) {
                    tally.facebook = true;
                } else if ("whatsapp".equals(channel)) {
                    tally.whatsapp = true;
                }
            }
            boolean waiting = false;
            for (int i = 0; i < rows.size(); i++) {
                ChatLog log = rows.get(i);
                tally.messages++;
                boolean recent = log.getCreatedAt() != null && !log.getCreatedAt().isBefore(cutoff);
                if (recent) {
                    tally.messages30d++;
                }
                if (log.isCacheHit()) {
                    tally.cacheHits++;
                    if (recent) {
                        tally.cacheHits30d++;
                    }
                }
                if (staffLog(log)) {
                    waiting = false;
                } else if (customerLog(log)) {
                    waiting = blank(log.getAnswer());
                }
            }
            if (waiting) {
                tally.unanswered++;
            }
        }
        Map<Long, Card> out = new LinkedHashMap<Long, Card>();
        for (Long agentId : agentIds) {
            Tally tally = tallies.get(agentId);
            out.put(agentId, cardFor(tally, knowledgeChunks, whatsapp, shared, facebook));
        }
        return out;
    }

    /** Connected number when the company stored one, otherwise the Meta phone number id. */
    static String whatsappNumber(String phoneNumberId, String connectedNumber) {
        String connected = connectedNumber == null ? "" : connectedNumber.trim();
        String id = phoneNumberId == null ? "" : phoneNumberId.trim();
        if (!connected.isEmpty() && !id.isEmpty() && !connected.equals(id)) {
            return connected + " · " + id;
        }
        if (!connected.isEmpty()) {
            return connected;
        }
        return id;
    }

    private static Card cardFor(Tally tally, long knowledge, String whatsapp, boolean shared, String facebook) {
        int channels = 0;
        StringBuilder label = new StringBuilder();
        if (tally.whatsapp || shared) {
            channels++;
            label.append("WhatsApp");
            if (!whatsapp.isEmpty()) {
                label.append(" ").append(whatsapp);
            }
        }
        if (tally.facebook) {
            channels++;
            if (label.length() > 0) {
                label.append(" · ");
            }
            label.append("Facebook");
            if (!facebook.isEmpty()) {
                label.append(" ").append(facebook);
            }
        }
        int rate = tally.messages == 0 ? 0 : (int) ((tally.cacheHits * 100L) / tally.messages);
        return new Card(tally.unanswered, tally.messages, tally.messages30d, tally.cacheHits, tally.cacheHits30d,
                rate, knowledge, channels, whatsapp, label.toString(), shared, tally.messages > 0);
    }

    private static Long ownerOf(Lead lead, List<ChatLog> rows, Set<Long> agentIds) {
        if (lead != null && lead.getChatbotAgentId() != null && agentIds.contains(lead.getChatbotAgentId())) {
            return lead.getChatbotAgentId();
        }
        Long tagged = null;
        for (int i = rows.size() - 1; i >= 0; i--) {
            Long id = rows.get(i).getChatbotAgentId();
            if (id != null && agentIds.contains(id)) {
                tagged = id;
                break;
            }
        }
        return tagged;
    }

    static boolean staffLog(ChatLog log) {
        if (log == null) {
            return false;
        }
        if ("[staff]".equals(log.getQuestion())) {
            return true;
        }
        return log.getAnswer() != null && log.getAnswer().startsWith("[staff]");
    }

    static boolean customerLog(ChatLog log) {
        if (log == null || staffLog(log)) {
            return false;
        }
        if ("[promo]".equals(log.getQuestion())
                || MetaSystemEvent.isSystemRow(log.getQuestion(), log.getAnswer(), log.getOutcome())) {
            return false;
        }
        return !blank(log.getQuestion());
    }

    private static String channelKey(String channel) {
        if (channel == null) {
            return "whatsapp";
        }
        String value = channel.trim().toLowerCase();
        if (value.isEmpty() || "whatsapp".equals(value)) {
            return "whatsapp";
        }
        return value;
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static int compareTime(Instant left, Instant right) {
        if (left == null && right == null) {
            return 0;
        }
        if (left == null) {
            return -1;
        }
        if (right == null) {
            return 1;
        }
        return left.compareTo(right);
    }

    private static int compareLong(Long left, Long right) {
        if (left == null && right == null) {
            return 0;
        }
        if (left == null) {
            return -1;
        }
        if (right == null) {
            return 1;
        }
        return left.compareTo(right);
    }

    private static final class Tally {
        private long unanswered;
        private long messages;
        private long messages30d;
        private long cacheHits;
        private long cacheHits30d;
        private boolean whatsapp;
        private boolean facebook;
    }
}
