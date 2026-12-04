package com.clinicbot.service;

/**
 * Industry chosen when a company is created. Funnel strategies stay on this category.
 */
public final class IndustryCatalog {

    private static final String[][] ALL = {
            {"beauty", "Beauty & Wellness"},
            {"fnb", "F&B / Restaurant"},
            {"healthcare", "Healthcare / Dental"},
            {"education", "Education / Tuition"},
            {"realestate", "Real Estate"},
            {"ecommerce", "E-commerce"},
            {"automotive", "Automotive"},
            {"professional", "Professional Services"},
            {"law", "Law / Legal"},
            {"technology", "Technology"},
            {"advertising", "Advertising / Marketing"},
            {"other", "Other"}
    };

    private IndustryCatalog() {
    }

    public static String[][] all() {
        return ALL;
    }

    public static boolean known(String id) {
        return name(id) != null;
    }

    public static String name(String id) {
        if (id == null) {
            return null;
        }
        String value = id.trim().toLowerCase();
        for (String[] row : ALL) {
            if (row[0].equals(value)) {
                return row[1];
            }
        }
        return null;
    }
}
