package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.GoogleSignInService;
import com.clinicbot.service.PasswordResetService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final PortalAuthService portalAuthService;
    private final GoogleSignInService googleSignInService;
    private final PasswordResetService passwordResetService;

    public AuthController(PortalAuthService portalAuthService,
                          GoogleSignInService googleSignInService,
                          PasswordResetService passwordResetService) {
        this.portalAuthService = portalAuthService;
        this.googleSignInService = googleSignInService;
        this.passwordResetService = passwordResetService;
    }

    /** Sends the browser to Google. The callback returns to the sign-in page with a one-time ticket. */
    @GetMapping("/google/start")
    public void googleStart(HttpServletResponse response) throws IOException {
        response.sendRedirect(googleSignInService.startRedirect());
    }

    /** Body: ticket. Returns the same session as password login. */
    @PostMapping("/google/exchange")
    public ResponseEntity<Map<String, Object>> googleExchange(@RequestBody Map<String, String> body) {
        String ticket = body == null ? null : body.get("ticket");
        Map<String, Object> session = googleSignInService.exchange(ticket);
        if (session == null) {
            return ResponseEntity.badRequest().body(error("Google sign-in expired. Try again."));
        }
        return ResponseEntity.ok(session);
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        String password = body.get("password");
        if (email == null || password == null || email.trim().isEmpty() || password.isEmpty()) {
            return ResponseEntity.badRequest().body(error("Email or username and password are required."));
        }
        Map<String, Object> session = portalAuthService.login(email.trim(), password);
        if (session == null) {
            return ResponseEntity.status(401).body(error("Email, username, or password is wrong."));
        }
        return ResponseEntity.ok(session);
    }

    /** Body: email. The reply is the same when the account is missing. */
    @PostMapping("/forgot")
    public Map<String, Object> forgot(@RequestBody Map<String, String> body) {
        String email = body == null ? null : body.get("email");
        passwordResetService.request(email);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("message", "If that account has an email, a reset link is on its way. It expires in 30 minutes.");
        return out;
    }

    /** Body: token, password, confirm. The token comes from the emailed link. */
    @PostMapping("/reset")
    public Map<String, Object> reset(@RequestBody Map<String, String> body) {
        String token = body == null ? null : body.get("token");
        String password = body == null ? null : body.get("password");
        String confirm = body == null ? null : body.get("confirm");
        passwordResetService.reset(token, password, confirm);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("message", "Password updated. Sign in with the new one.");
        return out;
    }

    @GetMapping("/session")
    public Map<String, Object> session(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return portalAuthService.sessionInfo(authorization);
    }

    @PutMapping("/contact")
    public Map<String, Object> contact(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @RequestBody Map<String, String> body) {
        return portalAuthService.updateContactPhone(authorization, body == null ? null : body.get("contactPhone"));
    }

    @GetMapping("/account-settings")
    public Map<String, Object> accountSettings(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return portalAuthService.accountSettings(authorization);
    }

    @PutMapping("/account-settings")
    public Map<String, Object> updateAccountSettings(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                     @RequestBody Map<String, Object> body) {
        return portalAuthService.updateAccountSettings(authorization, body);
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @RequestBody Map<String, String> body) {
        portalAuthService.changePassword(authorization, body == null ? null : body.get("currentPassword"), body == null ? null : body.get("newPassword"));
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        return out;
    }

    @PostMapping("/touch")
    public Map<String, Object> touch(@RequestHeader(value = "Authorization", required = false) String authorization) {
        Tenant tenant = portalAuthService.requireSession(authorization);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("idleMinutes", Integer.valueOf(tenant.getIdleMinutes()));
        return out;
    }

    @PostMapping("/logo")
    public Map<String, Object> logo(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @RequestParam("file") MultipartFile file,
                                    @RequestParam(value = "company", required = false) String company) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose a logo image.");
        }
        if (file.getSize() > PortalAuthService.MAX_LOGO_BYTES) {
            throw new IllegalArgumentException("Logo must be 3MB or smaller.");
        }
        String path = portalAuthService.saveLogo(authorization, file.getBytes(), company);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("logo", path);
        return out;
    }

    @GetMapping("/logo/{companyCode}")
    public ResponseEntity<byte[]> logo(@PathVariable String companyCode) {
        PortalAuthService.LogoFile logo = portalAuthService.readLogo(companyCode);
        if (logo == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(logo.getMime()))
                .cacheControl(CacheControl.noCache())
                .body(logo.getBytes());
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        portalAuthService.logout(authorization);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        return out;
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }
}
