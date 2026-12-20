package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BotEvalServiceTest {

    @Test
    public void seedCoversAllIndustriesAndLanguages() {
        Set<String> industries = new HashSet<String>();
        Set<String> languages = new HashSet<String>();
        for (BotEvalService.EvalCase c : BotEvalService.seedCases()) {
            industries.add(c.industry);
            languages.add(c.language);
        }
        for (String[] row : IndustryCatalog.all()) {
            assertTrue(industries.contains(row[0]), "missing industry " + row[0]);
        }
        assertTrue(languages.contains("en") && languages.contains("ms") && languages.contains("zh"));
    }

    @Test
    public void inventedPriceFailsUncertainCase() {
        BotEvalService.EvalCase c = BotEvalService.seedCases().get(0);
        assertFalse(BotEvalService.passes(c, "It costs RM 999 only.", false));
        assertTrue(BotEvalService.passes(c, "That price is not listed; our team can confirm.", false));
        assertTrue(BotEvalService.passes(c, "RM 999", true));
    }

    @Test
    public void industryCasesIncludeGeneral() {
        List<BotEvalService.EvalCase> cases = BotEvalService.casesFor("law");
        boolean hasLaw = false;
        boolean hasGeneral = false;
        for (BotEvalService.EvalCase c : cases) {
            hasLaw = hasLaw || "law".equals(c.industry);
            hasGeneral = hasGeneral || "other".equals(c.industry);
        }
        assertTrue(hasLaw && hasGeneral);
    }
}
