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
        if (isPromoAsk(question)) {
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

    /**
     * Stamp/loyalty ask in EN/BM/ZH/Manglish, including bare trigger words
     * customers actually send: stamp card, kad cop, mata ganjaran, 集点卡.
     */
    public static boolean isStampAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT).trim();
        return containsAny(t, "stamp", "loyalty", "reward", "kad setem", "kad cop", "cop card",
                "chop card", "collect chop", "kumpul cop", "mata ganjaran", "ganjaran",
                "印章", "盖章", "集点", "集章", "积分", "奖励", "点数")
                || containsWord(t, "points") || containsWord(t, "point")
                || containsWord(t, "mata") || containsWord(t, "cop");
    }

    /**
     * Promo ask in EN/BM/ZH/Manglish: promo, promosi, tawaran, voucher,
     * baucar, B2F1 / buy2free1 / beli 2 percuma 1 / 买二送一, 优惠, 促销.
     */
    public static boolean isPromoAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT).trim();
        if (containsAny(t, "promo", "promosi", "promotion", "offer", "tawaran", "discount",
                "diskaun", "voucher", "baucar", "coupon", "kupon", "优惠", "促销", "折扣",
                "优惠券", "礼券", "代金券")) {
            return true;
        }
        return isBuyFreeAsk(t);
    }

    /** Buy-X-free-Y in any spelling customers use. */
    public static boolean isBuyFreeAsk(String question) {
        if (question == null) {
            return false;
        }
        String compact = question.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\u4e00-\u9fff]+", "");
        return compact.matches(".*b[0-9]f[0-9].*")
                || compact.matches(".*buy[0-9](get)?free[0-9].*")
                || compact.matches(".*buy(two|three)free(one|two).*")
                || compact.matches(".*beli[0-9]percuma[0-9].*")
                || compact.matches(".*beli(dua|tiga)percuma(satu|dua).*")
                || containsAny(compact, "买二送一", "买2送1", "买三送一", "买3送1", "買二送一");
    }

    /** Stamp or promo intent: both route to the deterministic stamp-promo handler. */
    public static boolean isStampPromoAsk(String question) {
        return isStampAsk(question) || isPromoAsk(question);
    }

    static boolean containsWord(String text, String word) {
        return text != null && java.util.regex.Pattern
                .compile("(?<![a-z0-9])" + java.util.regex.Pattern.quote(word) + "(?![a-z0-9])")
                .matcher(text).find();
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
