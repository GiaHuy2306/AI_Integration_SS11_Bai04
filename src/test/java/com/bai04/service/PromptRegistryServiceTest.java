package com.bai04.service;

import com.bai04.dto.PromptRenderResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@DisplayName("Unit & Integration Tests for PromptRegistryService (Caching, Fallback, Compilation)")
class PromptRegistryServiceTest {

    @Autowired
    private PromptRegistryService promptRegistryService;

    @BeforeEach
    void setUp() {
        promptRegistryService.clearCache();
    }

    @Test
    @DisplayName("Test 1: Variable compilation replaces {{placeholder}} correctly")
    void testCompileVariables() {
        String template = "Xin chao {{user_name}}, so du la {{current_balance}} tai {{bank_name}}.";
        Map<String, Object> variables = Map.of(
                "user_name", "Nguyen Van A",
                "current_balance", "50,000,000 VND",
                "bank_name", "RikkeiPay Digital Bank"
        );

        String result = promptRegistryService.compileVariables(template, variables);

        assertNotNull(result);
        assertEquals("Xin chao Nguyen Van A, so du la 50,000,000 VND tai RikkeiPay Digital Bank.", result);
        System.out.println("[TEST 1 PASSED] Variable compilation verified: " + result);
    }

    @Test
    @DisplayName("Test 2: Defensive Fallback activates when Langfuse Server is offline (No Crash)")
    void testDefensiveFallbackWhenServerOffline() {
        Map<String, Object> variables = Map.of(
                "user_name", "Tran Thi B",
                "current_balance", "120,000,000 VND",
                "bank_policy", "Xac thuc OTP 2 lop"
        );

        PromptRenderResponse response = promptRegistryService.getPromptWithMetadata(
                "banking_transfer_prompt", variables
        );

        assertNotNull(response);
        assertEquals("DEFAULT_FALLBACK", response.getSource());
        assertTrue(response.getRenderedPrompt().contains("Tran Thi B"));
        assertTrue(response.getRenderedPrompt().contains("120,000,000 VND"));
        assertTrue(response.getRenderedPrompt().contains("Xac thuc OTP 2 lop"));

        System.out.println("[TEST 2 PASSED] Fallback triggered cleanly without crashing application.");
        System.out.println("Rendered Fallback Prompt:\n" + response.getRenderedPrompt());
    }

    @Test
    @DisplayName("Test 3: In-Memory Cache TTL provides 0ms latency on subsequent calls")
    void testInMemoryCacheLatency() {
        Map<String, Object> variables = Map.of(
                "user_name", "Le Van C",
                "current_balance", "10,000,000 VND",
                "bank_policy", "Chinh sach bao mat 2026"
        );

        // Lan 1: Cache Miss / Fetch or Fallback
        PromptRenderResponse call1 = promptRegistryService.getPromptWithMetadata("banking_transfer_prompt", variables);
        assertNotNull(call1);

        // Lan 2: Cache Hit (Latency ~ 0ms)
        PromptRenderResponse call2 = promptRegistryService.getPromptWithMetadata("banking_transfer_prompt", variables);
        assertNotNull(call2);
        assertEquals("IN_MEMORY_CACHE", call2.getSource());
        assertTrue(call2.getExecutionTimeMs() <= 5, "Cache hit should execute in ~0-5ms");

        System.out.println("[TEST 3 PASSED] Call 1 Source: " + call1.getSource() + " (" + call1.getExecutionTimeMs() + " ms) -> Call 2 Source: " +
                call2.getSource() + " (" + call2.getExecutionTimeMs() + " ms)");
    }

    @Test
    @DisplayName("Test 4: Clearing cache resets state and forces fresh fetch on next call")
    void testClearCache() {
        Map<String, Object> variables = Map.of("user_name", "User A", "current_balance", "0", "bank_policy", "Policy A");

        promptRegistryService.getPromptWithMetadata("test_prompt", variables);
        assertEquals(1, promptRegistryService.getCacheStats().size());

        promptRegistryService.clearCache();
        assertEquals(0, promptRegistryService.getCacheStats().size());

        System.out.println("[TEST 4 PASSED] Cache reset verified.");
    }
}
