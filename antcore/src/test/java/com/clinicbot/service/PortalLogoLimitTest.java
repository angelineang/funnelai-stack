package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

class PortalLogoLimitTest {

    @Test
    void rejectsLogoOverThreeMegabytes() {
        byte[] bytes = new byte[PortalAuthService.MAX_LOGO_BYTES + 1];
        bytes[0] = (byte) 0x89;
        bytes[1] = 0x50;
        bytes[2] = 0x4E;
        bytes[3] = 0x47;
        try {
            PortalAuthService.checkLogo(bytes);
            fail("oversized logo was accepted");
        } catch (IllegalArgumentException ex) {
            assertEquals("Logo must be 3MB or smaller.", ex.getMessage());
        }
    }

    @Test
    void acceptsPngAtThreeMegabytes() {
        byte[] bytes = new byte[PortalAuthService.MAX_LOGO_BYTES];
        bytes[0] = (byte) 0x89;
        bytes[1] = 0x50;
        bytes[2] = 0x4E;
        bytes[3] = 0x47;
        PortalAuthService.checkLogo(bytes);
    }

    @Test
    void acceptsJpegGifAndWebp() {
        PortalAuthService.checkLogo(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00});
        PortalAuthService.checkLogo(new byte[]{'G', 'I', 'F', '8', '9', 'a'});
        PortalAuthService.checkLogo(new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'});
    }

    @Test
    void rejectsAFileThatIsNotAnImage() {
        try {
            PortalAuthService.checkLogo(new byte[]{'n', 'o', 't', '-', 'a', 'n', '-', 'i', 'm', 'a', 'g', 'e'});
            fail("non-image was accepted");
        } catch (IllegalArgumentException ex) {
            assertEquals("Use a PNG, JPG, WEBP, or GIF logo.", ex.getMessage());
        }
    }
}
