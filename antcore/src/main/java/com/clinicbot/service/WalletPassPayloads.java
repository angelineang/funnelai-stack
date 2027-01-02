package com.clinicbot.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure builders for the Apple pass.json and the Google Wallet loyalty
 * class/object. Navy / gold / ivory to match the portal. The barcode is the
 * signed redeem token staff scan in the portal.
 */
final class WalletPassPayloads {

    static final String NAVY_RGB = "rgb(10, 22, 48)";
    static final String NAVY_HEX = "#0a1630";
    static final String GOLD_RGB = "rgb(216, 180, 106)";
    static final String IVORY_RGB = "rgb(244, 238, 226)";

    private WalletPassPayloads() {
    }

    static class Card {
        String tenantName = "";
        String customerName = "";
        String event = "Stamp card";
        String reward = "";
        int stamps;
        int goal = 10;
        String status = "active";
        String month = "";
        String color = "navy";
        Double nearbyLat;
        Double nearbyLng;
        String nearbyText = "";
    }

    static void applyDesign(Card card, com.clinicbot.domain.Tenant tenant) {
        if (card == null || tenant == null) return;
        // Per-promo colour (from the card view) wins; tenant colour is only the
        // legacy default when the program has no design of its own.
        if ("navy".equals(card.color) && tenant.getWalletCardColor() != null) {
            card.color = tenant.getWalletCardColor();
        }
        if (tenant.getWalletNearbyEnabled() != null && tenant.getWalletNearbyEnabled().booleanValue()
                && tenant.getWalletNearbyLat() != null && tenant.getWalletNearbyLng() != null) {
            card.nearbyLat = tenant.getWalletNearbyLat();
            card.nearbyLng = tenant.getWalletNearbyLng();
            card.nearbyText = tenant.getWalletNearbyText() == null ? "" : tenant.getWalletNearbyText();
        }
    }

    static String backgroundRgb(String color) {
        if ("emerald".equals(color)) return "rgb(6, 60, 46)";
        if ("rose".equals(color)) return "rgb(74, 18, 36)";
        if ("charcoal".equals(color)) return "rgb(24, 24, 28)";
        return NAVY_RGB;
    }

    static String backgroundHex(String color) {
        if ("emerald".equals(color)) return "#063c2e";
        if ("rose".equals(color)) return "#4a1224";
        if ("charcoal".equals(color)) return "#18181c";
        return NAVY_HEX;
    }

    static Card cardFrom(Map<String, Object> view, String tenantName, String customerName) {
        Card card = new Card();
        card.tenantName = tenantName == null ? "" : tenantName;
        card.customerName = customerName == null ? "" : customerName;
        if (view != null) {
            card.event = text(view.get("event"), text(view.get("name"), "Stamp card"));
            card.reward = text(view.get("reward"), "");
            card.stamps = number(view.get("stamps"));
            card.goal = Math.max(1, number(view.get("goal")));
            card.status = text(view.get("status"), "active");
            card.month = text(view.get("month"), "");
            card.color = LoyaltyPrograms.color(text(view.get("color"), "navy"));
        }
        return card;
    }

    static boolean voided(Card card) {
        return !"active".equals(card.status);
    }

    static String stampsLabel(Card card) {
        return card.stamps + " / " + card.goal;
    }

    static String statusLabel(Card card) {
        if ("redeemed".equals(card.status)) return "Redeemed";
        if ("expired".equals(card.status)) return "Expired";
        if ("inactive".equals(card.status)) return "Not active";
        if ("removed".equals(card.status)) return "Removed";
        return card.stamps >= card.goal ? "Ready to redeem" : "Active";
    }

    // ---------- Apple ----------

    static Map<String, Object> applePass(Card card, String passTypeId, String teamId,
                                         String orgName, String serialNumber,
                                         String authToken, String webServiceUrl,
                                         String redeemToken) {
        Map<String, Object> pass = new LinkedHashMap<String, Object>();
        pass.put("formatVersion", Integer.valueOf(1));
        pass.put("passTypeIdentifier", passTypeId);
        pass.put("teamIdentifier", teamId);
        pass.put("organizationName", orgName == null || orgName.trim().isEmpty()
                ? card.tenantName : orgName.trim());
        pass.put("serialNumber", serialNumber);
        pass.put("description", card.event + " stamp card");
        pass.put("logoText", card.tenantName);
        pass.put("foregroundColor", IVORY_RGB);
        pass.put("backgroundColor", backgroundRgb(card.color));
        pass.put("labelColor", GOLD_RGB);
        if (webServiceUrl != null && !webServiceUrl.isEmpty()) {
            pass.put("webServiceURL", webServiceUrl);
            pass.put("authenticationToken", authToken);
        }
        if (voided(card)) {
            pass.put("voided", Boolean.TRUE);
        }
        if (card.nearbyLat != null && card.nearbyLng != null) {
            Map<String, Object> location = new LinkedHashMap<String, Object>();
            location.put("latitude", card.nearbyLat);
            location.put("longitude", card.nearbyLng);
            if (!card.nearbyText.isEmpty()) location.put("relevantText", card.nearbyText);
            List<Map<String, Object>> locations = new ArrayList<Map<String, Object>>();
            locations.add(location);
            pass.put("locations", locations);
            pass.put("maxDistance", Integer.valueOf(500));
        }
        Map<String, Object> storeCard = new LinkedHashMap<String, Object>();
        storeCard.put("primaryFields", fields(field("stamps", "STAMPS", stampsLabel(card))));
        List<Map<String, Object>> secondary = new ArrayList<Map<String, Object>>();
        secondary.add(field("event", "CARD", card.event));
        secondary.add(field("status", "STATUS", statusLabel(card)));
        storeCard.put("secondaryFields", secondary);
        List<Map<String, Object>> auxiliary = new ArrayList<Map<String, Object>>();
        if (!card.reward.isEmpty()) auxiliary.add(field("reward", "REWARD", card.reward));
        if (!card.customerName.isEmpty()) auxiliary.add(field("member", "MEMBER", card.customerName));
        if (!card.month.isEmpty()) auxiliary.add(field("month", "MONTH", card.month));
        storeCard.put("auxiliaryFields", auxiliary);
        List<Map<String, Object>> back = new ArrayList<Map<String, Object>>();
        back.add(field("how", "How to redeem",
                "Show this pass to the team. They scan the QR code in the AntcoreAI portal to add a stamp or redeem a full card."));
        if (!card.reward.isEmpty()) back.add(field("rewardBack", "Reward", card.reward));
        storeCard.put("backFields", back);
        pass.put("storeCard", storeCard);
        Map<String, Object> barcode = new LinkedHashMap<String, Object>();
        barcode.put("format", "PKBarcodeFormatQR");
        barcode.put("message", redeemToken);
        barcode.put("messageEncoding", "iso-8859-1");
        barcode.put("altText", "Show to staff");
        List<Map<String, Object>> barcodes = new ArrayList<Map<String, Object>>();
        barcodes.add(barcode);
        pass.put("barcodes", barcodes);
        pass.put("barcode", barcode);
        return pass;
    }

    private static List<Map<String, Object>> fields(Map<String, Object> field) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        out.add(field);
        return out;
    }

    private static Map<String, Object> field(String key, String label, String value) {
        Map<String, Object> field = new LinkedHashMap<String, Object>();
        field.put("key", key);
        field.put("label", label);
        field.put("value", value);
        field.put("changeMessage", "%@");
        return field;
    }

    // ---------- Google ----------

    static String googleClassId(String issuerId, Long tenantId, String programId) {
        return issuerId + ".antcore_stamp_" + tenantId + "_" + sanitize(programId);
    }

    static String googleObjectId(String issuerId, String serialNumber) {
        return issuerId + ".antcore_" + WalletTokenService.sha256Hex(serialNumber).substring(0, 32);
    }

    static String sanitize(String value) {
        String out = value == null ? "card" : value.replaceAll("[^A-Za-z0-9_.-]", "_");
        return out.isEmpty() ? "card" : out;
    }

    /** Public fallback logo; Google requires programLogo on every loyalty class. */
    static final String DEFAULT_PROGRAM_LOGO_URL = "https://antcore.ai/antcore-mark.png";

    static String programLogoUrl(String candidate) {
        String url = candidate == null ? "" : candidate.trim();
        // Google fetches this server-side: it must be a public https image.
        if (!url.startsWith("https://") || url.contains("localhost")
                || url.contains("127.0.0.1")) {
            return DEFAULT_PROGRAM_LOGO_URL;
        }
        return url;
    }

    static Map<String, Object> googleClass(Card card, String classId) {
        return googleClass(card, classId, null);
    }

    static Map<String, Object> googleClass(Card card, String classId, String logoUrl) {
        Map<String, Object> loyaltyClass = new LinkedHashMap<String, Object>();
        loyaltyClass.put("id", classId);
        loyaltyClass.put("issuerName", card.tenantName);
        loyaltyClass.put("programName", card.event);
        // Required by the Google Wallet API: a class without programLogo is
        // rejected on insert (the admin issuer-list probe still passes, which
        // is why this only failed on the customer's first Add).
        Map<String, Object> sourceUri = new LinkedHashMap<String, Object>();
        sourceUri.put("uri", programLogoUrl(logoUrl));
        Map<String, Object> defaultValue = new LinkedHashMap<String, Object>();
        defaultValue.put("language", "en");
        defaultValue.put("value", (card.tenantName.isEmpty() ? "Stamp card" : card.tenantName)
                + " logo");
        Map<String, Object> contentDescription = new LinkedHashMap<String, Object>();
        contentDescription.put("defaultValue", defaultValue);
        Map<String, Object> programLogo = new LinkedHashMap<String, Object>();
        programLogo.put("sourceUri", sourceUri);
        programLogo.put("contentDescription", contentDescription);
        loyaltyClass.put("programLogo", programLogo);
        loyaltyClass.put("reviewStatus", "UNDER_REVIEW");
        loyaltyClass.put("hexBackgroundColor", backgroundHex(card.color));
        loyaltyClass.put("countryCode", "MY");
        return loyaltyClass;
    }

    static Map<String, Object> googleObject(Card card, String classId, String objectId,
                                            String redeemToken) {
        Map<String, Object> object = new LinkedHashMap<String, Object>();
        object.put("id", objectId);
        object.put("classId", classId);
        object.put("state", voided(card) ? "INACTIVE" : "ACTIVE");
        object.put("accountName", card.customerName.isEmpty() ? "Member" : card.customerName);
        object.put("accountId", objectId.substring(objectId.lastIndexOf('.') + 1));
        Map<String, Object> points = new LinkedHashMap<String, Object>();
        Map<String, Object> balance = new LinkedHashMap<String, Object>();
        balance.put("int", Integer.valueOf(card.stamps));
        points.put("label", "Stamps");
        points.put("balance", balance);
        object.put("loyaltyPoints", points);
        Map<String, Object> secondary = new LinkedHashMap<String, Object>();
        Map<String, Object> secondaryBalance = new LinkedHashMap<String, Object>();
        secondaryBalance.put("int", Integer.valueOf(card.goal));
        secondary.put("label", "Goal");
        secondary.put("balance", secondaryBalance);
        object.put("secondaryLoyaltyPoints", secondary);
        Map<String, Object> barcode = new LinkedHashMap<String, Object>();
        barcode.put("type", "QR_CODE");
        barcode.put("value", redeemToken);
        barcode.put("alternateText", "Show to staff");
        object.put("barcode", barcode);
        List<Map<String, Object>> modules = new ArrayList<Map<String, Object>>();
        modules.add(textModule("status", "Status", statusLabel(card) + " · " + stampsLabel(card)));
        if (!card.reward.isEmpty()) modules.add(textModule("reward", "Reward", card.reward));
        modules.add(textModule("how", "How to redeem",
                "Show this pass to the team. They scan the QR code in the AntcoreAI portal to add a stamp or redeem a full card."));
        object.put("textModulesData", modules);
        // No hexBackgroundColor here: it is a LoyaltyClass field, not a
        // LoyaltyObject field, and unknown fields can reject the insert.
        return object;
    }

    private static Map<String, Object> textModule(String id, String header, String body) {
        Map<String, Object> module = new LinkedHashMap<String, Object>();
        module.put("id", id);
        module.put("header", header);
        module.put("body", body);
        return module;
    }

    private static String text(Object value, String fallback) {
        return value == null || String.valueOf(value).trim().isEmpty()
                ? fallback : String.valueOf(value).trim();
    }

    private static int number(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
