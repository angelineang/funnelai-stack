package com.clinicbot.service;

import java.util.Locale;

/** Coarse intent label recorded on every bot reply for token-usage reporting. */
public final class ReplyIntent {

    public static final String PRICE = "price";
    public static final String BOOKING = "booking";
    public static final String BOOKING_STATUS = "booking_status";
    public static final String STAMP = "stamp";
    public static final String HOURS = "hours";
    public static final String LOCATION = "location";
    public static final String COMPLAINT = "complaint";
    public static final String HANDOVER = "handover";
    public static final String GREETING = "greeting";
    public static final String PROMO = "promo";
    public static final String PAYMENT = "payment";
    public static final String GENERAL = "general";

    private ReplyIntent() {
    }

    public static String classify(String question) {
        if (question == null) {
            return GENERAL;
        }
        String t = question.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) {
            return GENERAL;
        }
        if (isStampAsk(question) || LoyaltyService.wantsRedeem(question)) {
            return STAMP;
        }
        if (isBookingStatusAsk(t)) {
            return BOOKING_STATUS;
        }
        if (containsAny(t, "complaint", "complain", "angry", "terrible", "worst", "refund",
                "kecewa", "marah", "投诉", "退款", "生气", "差劲")) {
            return COMPLAINT;
        }
        if (containsAny(t, "human", "real person", "talk to staff", "speak to someone",
                "cakap dengan orang", "人工", "真人", "客服")) {
            return HANDOVER;
        }
        if (isPaymentAsk(t)) {
            return PAYMENT;
        }
        if (containsAny(t, "opening hour", "open today", "what time do you open", "what time you open",
                "business hour", "operating hour", "pukul berapa buka", "jam buka", "几点开门", "营业时间", "几点开")) {
            return HOURS;
        }
        if (containsAny(t, "where are you", "your location", "your address", "how to get there",
                "di mana", "alamat", "在哪里", "地址", "怎么去")) {
            return LOCATION;
        }
        if (containsAny(t, "how much", "price", "cost", "fee", "charge", "berapa harga", "harga",
                "多少钱", "价格", "收费", "价钱")) {
            return PRICE;
        }
        if (containsAny(t, "promo", "promotion", "discount", "offer", "优惠", "促销", "折扣")) {
            return PROMO;
        }
        if (containsAny(t, "book", "booking", "appointment", "reserve", "reservation", "slot",
                "tempah", "预约", "預訂", "订位")) {
            return BOOKING;
        }
        if (t.length() <= 24 && containsAny(t, "hello", "hi", "hey", "halo", "hai", "你好", "您好", "早上好")) {
            return GREETING;
        }
        return GENERAL;
    }

    /** Customer wants to pay / asks for deposit or payment link. Refund stays complaint. */
    public static boolean isPaymentAsk(String lower) {
        if (lower == null) {
            return false;
        }
        return containsAny(lower, "payment link", "pay now", "how to pay", "how do i pay",
                "make payment", "deposit", "pay deposit", "bayar", "pembayaran", "depositkan",
                "付款", "支付", "定金", "订金", "付款链接", "怎么付");
    }

    public static boolean isBookingStatusAsk(String lower) {
        if (lower == null) {
            return false;
        }
        boolean bookingWord = containsAny(lower, "booking", "appointment", "reservation", "tempahan", "预约");
        boolean statusWord = containsAny(lower, "status", "confirmed", "confirm", "approved",
                "is my", "my booking", "check my", "sudah sah", "确认了吗", "状态", "查一下");
        return bookingWord && statusWord;
    }

    public static boolean isHoursAsk(String question) {
        return HOURS.equals(classify(question));
    }

    public static boolean isLocationAsk(String question) {
        return LOCATION.equals(classify(question));
    }

    /** Any stamp-card ask, including the bare trigger words customers actually send. */
    public static boolean isStampAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT).trim();
        return containsAny(t, "stamp", "loyalty", "reward card", "my reward", "my rewards",
                "reward points", "kad setem", "ganjaran saya", "印章", "盖章", "积分卡", "我的奖励", "我的积分");
    }

    public static boolean isStampBalanceAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT);
        return isStampAsk(question)
                && containsAny(t, "how many", "balance", "left", "check", "status", "berapa", "多少", "还差", "查");
    }

    static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (n != null && !n.isEmpty() && text.contains(n)) {
                return true;
            }
        }
        return false;
    }
}
