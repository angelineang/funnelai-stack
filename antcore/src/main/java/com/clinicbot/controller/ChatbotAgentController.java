package com.clinicbot.controller;

import com.clinicbot.service.ChatbotAgentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/child/{tenantCode}/agents")
public class ChatbotAgentController {

    private final ChatbotAgentService chatbotAgentService;

    public ChatbotAgentController(ChatbotAgentService chatbotAgentService) {
        this.chatbotAgentService = chatbotAgentService;
    }

    @GetMapping
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        return chatbotAgentService.list(authorization, tenantCode);
    }

    @PostMapping
    public Map<String, Object> create(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode,
                                      @RequestBody Map<String, Object> body) {
        return chatbotAgentService.create(authorization, tenantCode, body);
    }

    @PutMapping("/{agentId}/personality")
    public Map<String, Object> personality(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable String tenantCode,
                                           @PathVariable Long agentId,
                                           @RequestBody Map<String, Object> body) {
        return chatbotAgentService.updatePersonality(authorization, tenantCode, agentId, body);
    }
}
