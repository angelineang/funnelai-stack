package com.clinicbot.controller;

import com.clinicbot.service.EngineStackService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/engines")
public class EngineController {

    private final EngineStackService engineStackService;

    public EngineController(EngineStackService engineStackService) {
        this.engineStackService = engineStackService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> stack(@PathVariable String tenantCode) {
        return engineStackService.stack(tenantCode);
    }

    @PostMapping("/{tenantCode}")
    public ResponseEntity<Map<String, Object>> assign(@PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(engineStackService.assign(tenantCode, body.get("role"), body.get("engineId")));
        } catch (IllegalArgumentException ex) {
            Map<String, Object> err = new HashMap<String, Object>();
            err.put("message", ex.getMessage());
            return ResponseEntity.badRequest().body(err);
        }
    }
}
