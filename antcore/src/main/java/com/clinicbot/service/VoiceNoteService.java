package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class VoiceNoteService {
    private final TenantRepository tenants;
    private final ChatLogRepository chats;
    private final LeadRepository leads;
    private final OpenAiClientService openAi;
    private final MetaWhatsAppService whatsApp;
    private final FacebookMessengerService messenger;
    private final ConversationService conversation;
    private SpeechmaticsTranscriptionService speechmatics;

    public VoiceNoteService(TenantRepository tenants, ChatLogRepository chats, LeadRepository leads,
                            OpenAiClientService openAi, MetaWhatsAppService whatsApp,
                            FacebookMessengerService messenger, ConversationService conversation) {
        this.tenants = tenants; this.chats = chats; this.leads = leads; this.openAi = openAi;
        this.whatsApp = whatsApp; this.messenger = messenger; this.conversation = conversation;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSpeechmatics(SpeechmaticsTranscriptionService speechmatics) {
        this.speechmatics = speechmatics;
    }

    public boolean transcriptionEnabled(Tenant tenant) {
        return tenant.getVoiceTranscriptionEnabled() == null || tenant.getVoiceTranscriptionEnabled();
    }
    public boolean botVoiceEnabled(Tenant tenant) {
        return tenant.getBotVoiceEnabled() == null || tenant.getBotVoiceEnabled();
    }
    public boolean textFallback(Tenant tenant) {
        return tenant.getBotVoiceTextFallback() == null || tenant.getBotVoiceTextFallback();
    }

    public Map<String, Object> settings(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("transcriptionConfigured", openAi.voiceConfigured() && transcriptionEnabled(tenant));
        out.put("transcriptionEnabled", transcriptionEnabled(tenant));
        out.put("botVoiceEnabled", botVoiceEnabled(tenant));
        out.put("textFallback", textFallback(tenant));
        out.put("botVoiceLanguage", tenant.getBotVoiceLanguage() == null ? "match" : tenant.getBotVoiceLanguage());
        out.put("transcriptionProvider", speechmatics != null && speechmatics.configured()
                ? "speechmatics" : "openai");
        if (speechmatics != null) {
            out.put("speechmatics", speechmatics.status());
            out.put("transcriptionUsage", speechmatics.usageFor(tenant.getId()));
        }
        return out;
    }

    @Transactional
    public Map<String, Object> saveSettings(Tenant tenant, Map<String, Object> body) {
        if (body.containsKey("transcriptionEnabled")) tenant.setVoiceTranscriptionEnabled(bool(body.get("transcriptionEnabled")));
        if (body.containsKey("botVoiceEnabled")) tenant.setBotVoiceEnabled(bool(body.get("botVoiceEnabled")));
        if (body.containsKey("textFallback")) tenant.setBotVoiceTextFallback(bool(body.get("textFallback")));
        if (body.containsKey("botVoiceLanguage")) tenant.setBotVoiceLanguage(String.valueOf(body.get("botVoiceLanguage")));
        tenants.save(tenant);
        return settings(tenant);
    }

    public String transcribe(Tenant tenant, byte[] bytes, String mime) {
        if (!transcriptionEnabled(tenant)) return "";
        // Speechmatics Melia only when explicitly enabled + keyed; OpenAI
        // gpt-transcribe is the default and the fallback on any failure.
        if (speechmatics != null && speechmatics.configured()) {
            long started = System.currentTimeMillis();
            try {
                String heard = speechmatics.transcribe(bytes, filename(mime));
                speechmatics.recordUsage(tenant.getId(), "speechmatics", true,
                        bytes == null ? 0 : bytes.length, System.currentTimeMillis() - started);
                return heard;
            } catch (RuntimeException ex) {
                speechmatics.recordUsage(tenant.getId(), "speechmatics", false,
                        bytes == null ? 0 : bytes.length, System.currentTimeMillis() - started);
            }
        }
        if (!openAi.voiceConfigured()) return "";
        long started = System.currentTimeMillis();
        try {
            String heard = openAi.transcribe(bytes, filename(mime));
            if (speechmatics != null) {
                speechmatics.recordUsage(tenant.getId(), "openai", true,
                        bytes == null ? 0 : bytes.length, System.currentTimeMillis() - started);
            }
            return heard;
        } catch (RuntimeException ex) {
            if (speechmatics != null) {
                speechmatics.recordUsage(tenant.getId(), "openai", false,
                        bytes == null ? 0 : bytes.length, System.currentTimeMillis() - started);
            }
            throw ex;
        }
    }

    public static String filename(String mime) {
        String v = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (v.contains("mpeg") || v.contains("mp3")) return "voice.mp3";
        if (v.contains("mp4") || v.contains("m4a")) return "voice.m4a";
        if (v.contains("wav")) return "voice.wav";
        if (v.contains("webm")) return "voice.webm";
        return "voice.ogg";
    }

    public static String detectLanguage(String text) {
        if (text == null) return "English";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') return "中文";
        }
        String lower = " " + text.toLowerCase(Locale.ROOT) + " ";
        String[] bm = {" saya ", " nak ", " boleh ", " terima kasih ", " tolong ", " tempah ", " pagi ", " petang ", " berapa ", " ada "};
        int hits = 0;
        for (String w : bm) if (lower.contains(w)) hits++;
        return hits >= 2 ? "Bahasa Malaysia" : "English";
    }

    /** Attach inbound voice audio+transcript to the newest chat row for this customer. */
    @Transactional
    public void attachQuestion(Tenant tenant, String waUser, byte[] bytes, String mime, String transcript) {
        List<ChatLog> rows = chats.findByTenantIdAndWaUserOrderByIdDesc(tenant.getId(), waUser,
                org.springframework.data.domain.PageRequest.of(0, 1));
        if (rows.isEmpty()) return;
        ChatLog row = rows.get(0);
        row.setQuestionMediaKind("voice");
        row.setQuestionTranscript(transcript);
        row.setDetectedLanguage(detectLanguage(transcript));
        row.setQuestionAudioMime(mime);
        if (bytes != null && bytes.length <= 8 * 1024 * 1024) {
            row.setQuestionAudioBase64(Base64.getEncoder().encodeToString(bytes));
        }
        Lead lead = leads.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead != null) row.setBranchId(lead.getBranchId());
        chats.save(row);
    }

    /** Bot voice reply after the text reply: TTS + send on the customer's channel. */
    public void botVoiceReply(Tenant tenant, String waUser, String answerText) {
        if (!botVoiceEnabled(tenant) || answerText == null || answerText.trim().isEmpty()) return;
        byte[] mp3 = openAi.speech(answerText);
        String sentId = sendAudio(tenant, waUser, mp3, "audio/mpeg");
        List<ChatLog> rows = chats.findByTenantIdAndWaUserOrderByIdDesc(tenant.getId(), waUser,
                org.springframework.data.domain.PageRequest.of(0, 1));
        if (!rows.isEmpty()) {
            ChatLog row = rows.get(0);
            row.setAnswerMediaKind("voice");
            row.setAnswerTranscript(answerText);
            row.setAnswerAudioMime("audio/mpeg");
            row.setAnswerAudioBase64(Base64.getEncoder().encodeToString(mp3));
            if (sentId != null && !"mock".equals(sentId)) row.setOutboundExternalId(sentId);
            chats.save(row);
        }
    }

    public String sendAudio(Tenant tenant, String waUser, byte[] bytes, String mime) {
        Lead lead = leads.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        String channel = ChannelRouting.resolve(lead, waUser);
        if (ChannelRouting.INSTAGRAM.equals(channel)) return messenger.sendAudioToInstagram(tenant, waUser, bytes, mime);
        if (ChannelRouting.FACEBOOK.equals(channel)) return messenger.sendAudioToCompany(tenant, waUser, bytes, mime);
        if (ChannelRouting.WEBSITE.equals(channel)) return "web";
        String target = waUser;
        if (lead != null && lead.getWaBsuid() != null && !lead.getWaBsuid().trim().isEmpty()
                && com.clinicbot.util.PhoneNumbers.canonical(target) == null
                && !com.clinicbot.util.WhatsAppIdentity.isBsuid(target)) {
            target = lead.getWaBsuid().trim();
        }
        return whatsApp.sendAudio(conversation.clinicPhoneNumberId(tenant), target, bytes, mime);
    }

    /** Staff voice reply: transcribe for search/learning, store audio, send on channel. */
    @Transactional
    public ChatLog staffVoiceReply(Tenant tenant, String waUser, byte[] bytes, String mime) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Record a voice reply first");
        if (bytes.length > 8 * 1024 * 1024) throw new IllegalArgumentException("Voice reply is too long");
        String transcript = "";
        try { transcript = transcribe(tenant, bytes, mime); } catch (RuntimeException ignored) { }
        String sentId = sendAudio(tenant, waUser, bytes, mime);
        ChatLog log = new ChatLog();
        log.setTenantId(tenant.getId());
        log.setWaUser(waUser);
        log.setQuestion("[staff]");
        log.setAnswer("[staff] " + (transcript.isEmpty() ? "(voice reply)" : transcript));
        log.setEmotion("staff");
        log.setAnswerMediaKind("voice");
        log.setAnswerTranscript(transcript);
        log.setDetectedLanguage(detectLanguage(transcript));
        log.setAnswerAudioMime(mime);
        log.setAnswerAudioBase64(Base64.getEncoder().encodeToString(bytes));
        log.setDeliveryStatus("mock".equals(sentId) ? "mock" : "sent");
        if (sentId != null && !"mock".equals(sentId) && !"web".equals(sentId)) log.setOutboundExternalId(sentId);
        Lead lead = leads.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead != null) {
            log.setBranchId(lead.getBranchId());
            lead.setLastMessageAt(java.time.Instant.now());
            leads.save(lead);
        }
        return chats.save(log);
    }

    /** Download Messenger/IG audio from Meta CDN only (SSRF guard), 8MB cap. */
    public byte[] downloadMetaAudio(String url) {
        if (url == null || !url.startsWith("https://")) return null;
        try {
            java.net.URL u = new java.net.URL(url);
            String host = u.getHost().toLowerCase(Locale.ROOT);
            if (!(host.endsWith(".fbcdn.net") || host.endsWith(".facebook.com")
                    || host.endsWith(".instagram.com") || host.contains("cdninstagram"))) return null;
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(10000); conn.setReadTimeout(30000);
            if (conn.getResponseCode() >= 400) return null;
            java.io.InputStream in = conn.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 8 * 1024 * 1024) return null;
            }
            return out.toByteArray();
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean bool(Object v) {
        return v instanceof Boolean ? (Boolean) v : Boolean.parseBoolean(String.valueOf(v));
    }
}
