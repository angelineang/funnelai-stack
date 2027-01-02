package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DeterministicReplyServiceTest {

    @Test
    public void extractsStoredHoursAndAddressLinesOnly() {
        assertEquals("Opening hours: Mon-Sat 9:00am - 6:00pm",
                DeterministicReplyService.extractLine(
                        "Welcome\nOpening hours: Mon-Sat 9:00am - 6:00pm\nSee you", true));
        assertEquals("Address: 12 Jalan Kuchai Lama, 58200 Kuala Lumpur",
                DeterministicReplyService.extractLine(
                        "Address: 12 Jalan Kuchai Lama, 58200 Kuala Lumpur", false));
        assertNull(DeterministicReplyService.extractLine("We are friendly and helpful", true));
        assertNull(DeterministicReplyService.extractLine("We are friendly and helpful", false));
    }

    @Test
    public void pendingBookingNeverPromisesSlot() {
        BookingRequest booking = new BookingRequest();
        booking.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        booking.setPreferredDate("Saturday");
        booking.setPreferredTime("10am");
        String en = DeterministicReplyService.bookingStatus(booking, "en");
        assertTrue(en.contains("team for confirmation"));
        assertTrue(!en.toLowerCase().contains("booking is confirmed"));
        assertTrue(DeterministicReplyService.bookingStatus(booking, "zh").contains("团队确认"));
        assertTrue(DeterministicReplyService.bookingStatus(booking, "ms").contains("pasukan kami"));
    }

    @Test
    public void intentClassification() {
        assertEquals(ReplyIntent.PRICE, ReplyIntent.classify("How much is facial?"));
        assertEquals(ReplyIntent.HOURS, ReplyIntent.classify("你们几点开门？"));
        assertEquals(ReplyIntent.LOCATION, ReplyIntent.classify("Where are you located?"));
        assertEquals(ReplyIntent.BOOKING_STATUS, ReplyIntent.classify("Is my booking confirmed?"));
        assertTrue(ReplyIntent.isStampBalanceAsk("How many stamps do I have left?"));
        assertEquals(ReplyIntent.STAMP, ReplyIntent.classify("Stamp card"));
        assertEquals(ReplyIntent.STAMP, ReplyIntent.classify("my reward"));
        assertTrue(ReplyIntent.isStampAsk("kad setem saya"));
        String[] stampAsks = {"loyalty card", "reward", "my points", "kad cop",
                "mata ganjaran", "印章卡", "集点卡", "我的积分"};
        for (String ask : stampAsks) {
            assertTrue(ReplyIntent.isStampAsk(ask), ask);
        }
        String[] promoAsks = {"promo", "promotion", "offer", "voucher", "B2F1",
                "buy2free1", "buy 2 free 1", "promosi", "tawaran", "baucar",
                "beli 2 percuma 1", "优惠", "促销", "买二送一", "got promo ah"};
        for (String ask : promoAsks) {
            assertTrue(ReplyIntent.isPromoAsk(ask), ask);
            assertTrue(ReplyIntent.isStampPromoAsk(ask), ask);
        }
    }
}
