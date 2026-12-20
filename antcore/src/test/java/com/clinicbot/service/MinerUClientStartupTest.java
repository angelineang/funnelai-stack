package com.clinicbot.service;

import com.clinicbot.config.MinerUProperties;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class MinerUClientStartupTest {

    @Test
    void springCanCreateMinerUClient() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(MinerUProperties.class, MinerUClient.class);
        context.refresh();
        try {
            MinerUClient client = context.getBean(MinerUClient.class);
            assertNotNull(client);
            assertFalse(client.enabled());
        } finally {
            context.close();
        }
    }
}
