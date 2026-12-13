package com.clinicbot.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelemetrySchemaRunnerTest {

    @Test
    void widensOnlyAShorterVarchar() {
        assertTrue(TelemetrySchemaRunner.needsWiden(Integer.valueOf(64)));
        assertFalse(TelemetrySchemaRunner.needsWiden(Integer.valueOf(128)));
        assertFalse(TelemetrySchemaRunner.needsWiden(Integer.valueOf(256)));
        assertFalse(TelemetrySchemaRunner.needsWiden(null));
    }
}
