package com.clinicbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ClinicWhatsappBotApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClinicWhatsappBotApplication.class, args);
    }
}
