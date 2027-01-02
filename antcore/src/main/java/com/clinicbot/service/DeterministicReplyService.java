package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Zero-token template answers when intent is clear AND stored data exists.
 * Returns null to fall through to the LLM. Never invents facts.
 */
@Service
public class DeterministicReplyService {

    private static final Pattern TIME_LINE = Pattern.compile(
            "(?i)(\\b\\d{1,2}[:.]\\d{2}\\s*(am|pm)?\\b.*\\b\\d{1,2}[:.]\\d{2}\\s*(am|pm)?\\b)"
                    + "|(opening|business|operating)\\s*hours|jam\\s*operasi|营业时间");
    private static final Pattern ADDRESS_LINE = Pattern.compile(
            "(?i)(jalan|jln\\.|street|road|avenue|persiaran|lebuh|alamat|address|地址)"
                    + ".*(\\d{5}|kuala lumpur|selangor|petaling|jalan|jln)");

    private final LoyaltyService loyaltyService;
    private CustomerPaymentService customerPaymentService;
    private CatalogService catalogService;
    private final BookingRequestRepository bookingRequestRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;

    public DeterministicReplyService(LoyaltyService loyaltyService,
                                     BookingRequestRepository bookingRequestRepository,
                                     KnowledgeChunkRepository knowledgeChunkRepository) {
        this.loyaltyService = loyaltyService;
        this.bookingRequestRepository = bookingRequestRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
    }

    public static class Reply {
        public final String text;
        public final String intent;

        Reply(String text, String intent) {
            this.text = text;
            this.intent = intent;
        }
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPaymentService(CustomerPaymentService customerPaymentService) {
        this.customerPaymentService = customerPaymentService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCatalogService(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    /** Null = no deterministic answer; caller falls through to RAG/LLM. */
    public Reply reply(Tenant tenant, Lead lead, String userId, String text, String locale) {
        if (tenant == null || text == null) {
            return null;
        }
        String intent = ReplyIntent.classify(text);
        if (loyaltyService != null) {
            // Stamp card / my reward / a stamp promo name is a stored-data
            // command, never an LLM question. Null = not a stamp trigger.
            String stamp = loyaltyService.customerStampReply(tenant, lead, text, locale);
            if (stamp != null && !stamp.trim().isEmpty()) {
                return new Reply(stamp.trim(), ReplyIntent.STAMP);
            }
        }
        if (catalogService != null) {
            // Menu / shop / cart / checkout by business type. Null means
            // not a catalog command; normal flow continues. A SERVICE
            // business gets the booking menu, never a retail cart.
            String catalog = catalogService.chatReply(tenant, lead, userId, text, locale);
            if (catalog != null) {
                return new Reply(catalog, "catalog");
            }
        }
        if (ReplyIntent.PAYMENT.equals(intent) && tenant.isSkillPayment()
                && customerPaymentService != null) {
            // Only a team-approved amount/link is ever sent; otherwise the
            // service reply says the team confirms the amount first.
            return new Reply(customerPaymentService.botPaymentReply(tenant, lead, userId, locale),
                    ReplyIntent.PAYMENT);
        }
        if (ReplyIntent.STAMP.equals(intent) && ReplyIntent.isStampBalanceAsk(text)) {
            String status = loyaltyService == null ? null : loyaltyService.statusForCustomer(tenant, lead);
            if (status != null && !status.trim().isEmpty()) {
                return new Reply(status.trim(), ReplyIntent.STAMP);
            }
            return null;
        }
        if (ReplyIntent.BOOKING_STATUS.equals(intent)) {
            BookingRequest booking = bookingRequestRepository == null ? null
                    : bookingRequestRepository
                    .findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(tenant.getId(), userId)
                    .orElse(null);
            if (booking == null) {
                return new Reply(noBooking(locale), ReplyIntent.BOOKING_STATUS);
            }
            return new Reply(bookingStatus(booking, locale), ReplyIntent.BOOKING_STATUS);
        }
        if (ReplyIntent.HOURS.equals(intent) || ReplyIntent.LOCATION.equals(intent)) {
            String line = knowledgeLine(tenant.getId(), ReplyIntent.HOURS.equals(intent));
            if (line != null) {
                return new Reply(prefix(intent, locale) + line, intent);
            }
            return null;
        }
        return null;
    }

    private String knowledgeLine(Long tenantId, boolean hours) {
        if (knowledgeChunkRepository == null) {
            return null;
        }
        List<String> contents = knowledgeChunkRepository.findContentsByTenantId(tenantId);
        if (contents == null) {
            return null;
        }
        for (String content : contents) {
            String line = extractLine(content, hours);
            if (line != null) {
                return line;
            }
        }
        return null;
    }

    /** First stored line that clearly states hours/address, verbatim. Null when unclear. */
    static String extractLine(String content, boolean hours) {
        if (content == null) {
            return null;
        }
        for (String raw : content.split("\\n")) {
            String line = raw.trim();
            if (line.length() < 8 || line.length() > 220) {
                continue;
            }
            boolean match = hours ? TIME_LINE.matcher(line).find() : ADDRESS_LINE.matcher(line).find();
            if (match) {
                return line;
            }
        }
        return null;
    }

    static String bookingStatus(BookingRequest booking, String locale) {
        String status = booking.getStatus() == null ? "" : booking.getStatus();
        String when = joinNonBlank(booking.getPreferredDate(), booking.getPreferredTime());
        if (BookingRequest.CONFIRMED.equals(status)) {
            return pick(locale,
                    "Your booking is confirmed" + (when.isEmpty() ? "." : " for " + when + ".")
                            + " See you then!",
                    "Tempahan anda telah disahkan" + (when.isEmpty() ? "." : " untuk " + when + ".")
                            + " Jumpa nanti!",
                    "您的预约已确认" + (when.isEmpty() ? "。" : "，时间为 " + when + "。") + "到时见！");
        }
        if (BookingRequest.REJECTED.equals(status)) {
            return pick(locale,
                    "That requested time was not available. Please share another date/time and our team will check.",
                    "Masa yang diminta tidak tersedia. Sila beri tarikh/masa lain dan pasukan kami akan semak.",
                    "您请求的时段无法安排。请提供其他日期/时间，我们的团队会为您确认。");
        }
        // COLLECTING / SENT_TO_RECEPTIONIST: team still confirming — never promise the slot.
        return pick(locale,
                "Your booking request" + (when.isEmpty() ? "" : " for " + when)
                        + " is with our team for confirmation. We will message you once it is confirmed.",
                "Permintaan tempahan anda" + (when.isEmpty() ? "" : " untuk " + when)
                        + " sedang disemak oleh pasukan kami. Kami akan mesej anda sebaik sahaja disahkan.",
                "您的预约请求" + (when.isEmpty() ? "" : "（" + when + "）")
                        + "已交由我们的团队确认，确认后会立即通知您。");
    }

    private static String noBooking(String locale) {
        return pick(locale,
                "I don't see a booking request under this number yet. Tell me the service, date and time and our team will check availability.",
                "Saya belum nampak permintaan tempahan untuk nombor ini. Beritahu servis, tarikh dan masa, pasukan kami akan semak.",
                "我还没有看到这个号码的预约请求。告诉我服务、日期和时间，我们的团队会为您确认。");
    }

    private static String prefix(String intent, String locale) {
        if (ReplyIntent.HOURS.equals(intent)) {
            return pick(locale, "Our opening hours: ", "Waktu operasi kami: ", "我们的营业时间：");
        }
        return pick(locale, "You can find us at: ", "Lokasi kami: ", "我们的地址：");
    }

    static String pick(String locale, String en, String ms, String zh) {
        String code = locale == null ? "" : locale.toLowerCase(Locale.ROOT);
        if (code.startsWith("ms") || code.startsWith("my") || code.startsWith("bm")) {
            return ms;
        }
        if (code.startsWith("zh") || code.startsWith("yue")) {
            return zh;
        }
        return en;
    }

    private static String joinNonBlank(String a, String b) {
        StringBuilder sb = new StringBuilder();
        if (a != null && !a.trim().isEmpty()) {
            sb.append(a.trim());
        }
        if (b != null && !b.trim().isEmpty()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(b.trim());
        }
        return sb.toString();
    }
}
