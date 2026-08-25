package com.bai04.controller;

import com.bai04.dto.PromptRenderRequest;
import com.bai04.dto.PromptRenderResponse;
import com.bai04.service.PromptRegistryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/prompts")
@RequiredArgsConstructor
public class PromptController {

    private final PromptRegistryService promptRegistryService;

    @PostMapping("/render")
    public ResponseEntity<PromptRenderResponse> renderPrompt(@RequestBody(required = false) PromptRenderRequest request) {
        if (request == null || request.getPromptName() == null) {
            Map<String, Object> defaultVars = new HashMap<>();
            defaultVars.put("user_name", "Nguyen Van A");
            defaultVars.put("current_balance", "50,000,000 VND");
            defaultVars.put("bank_policy", "Giao dich tren 20,000,000 VND bat buoc xac thuc sinh trac hoc (FaceID/Van tay).");

            request = PromptRenderRequest.builder()
                    .promptName("banking_transfer_prompt")
                    .variables(defaultVars)
                    .build();
        }

        PromptRenderResponse response = promptRegistryService.getPromptWithMetadata(
                request.getPromptName(),
                request.getVariables()
        );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/clear-cache")
    public ResponseEntity<Map<String, Object>> clearCache() {
        promptRegistryService.clearCache();
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Prompt In-Memory Cache cleared successfully"
        ));
    }

    @GetMapping("/cache-stats")
    public ResponseEntity<Map<String, Object>> getCacheStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalCachedEntries", promptRegistryService.getCacheStats().size());
        stats.put("cachedEntries", promptRegistryService.getCacheStats());
        return ResponseEntity.ok(stats);
    }
}
