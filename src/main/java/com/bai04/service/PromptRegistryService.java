package com.bai04.service;

import com.bai04.config.LangfuseConfig;
import com.bai04.dto.PromptRenderResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.langfuse.client.LangfuseClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service quản lý System Prompt tập trung từ Langfuse Prompt Registry
 * Tích hợp kiến trúc 4 tầng:
 * 1. In-Memory Cache (TTL 60s) - Giảm Latency xuống ~0ms
 * 2. Remote Fetch - Lấy Prompt mới nhất theo nhãn Production từ Langfuse
 * 3. Defensive Fallback - Tự động suy biến về Fallback Prompt khi Server Offline
 * 4. Compile Variables - Thay thế an toàn các biến giữ chỗ Mustache {{variable}}
 */
@Slf4j
@Service
public class PromptRegistryService {

    public static final String DEFAULT_FALLBACK_PROMPT = """
            Bạn là Trợ lý Ngân hàng số RikkeiPay AI Assistant.
            Khách hàng: {{user_name}}
            Số dư khả dụng hiện tại: {{current_balance}}
            Chính sách ngân hàng: {{bank_policy}}
            Hướng dẫn: Hãy hỗ trợ khách hàng thực hiện các giao dịch an toàn, bảo mật và chính xác theo quy định ngân hàng.
            """;

    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\{\\{([^}]+)\\}\\}");
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;

    private final LangfuseConfig langfuseConfig;
    private final LangfuseClient langfuseClient;

    // In-Memory Cache lưu trữ Prompt kèm Timestamp hết hạn (TTL)
    public record CacheEntry(String rawPrompt, long expireAtMillis, String source) {}
    private final Map<String, CacheEntry> promptCache = new ConcurrentHashMap<>();

    public PromptRegistryService(LangfuseConfig langfuseConfig, LangfuseClient langfuseClient) {
        this.langfuseConfig = langfuseConfig;
        this.langfuseClient = langfuseClient;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(langfuseConfig.getNetworkTimeoutMs()))
                .build();
    }

    /**
     * Lấy và render System Prompt từ Langfuse Registry kèm Caching và Fallback
     */
    public String getPrompt(String promptName, Map<String, Object> variables) {
        PromptRenderResponse response = getPromptWithMetadata(promptName, variables);
        return response.getRenderedPrompt();
    }

    /**
     * Lấy Prompt kèm thông tin đo đạc (Metadata, Source, Execution Latency)
     */
    public PromptRenderResponse getPromptWithMetadata(String promptName, Map<String, Object> variables) {
        long startTime = System.currentTimeMillis();
        long now = System.currentTimeMillis();

        // -------------------------------------------------------------
        // TẦNG 1: IN-MEMORY CACHE (TTL CHECK)
        // -------------------------------------------------------------
        CacheEntry cached = promptCache.get(promptName);
        if (cached != null && cached.expireAtMillis() > now) {
            long latency = System.currentTimeMillis() - startTime;
            log.info(">>> [TẦNG 1: CACHE HIT] Lấy prompt '{}' từ In-Memory Cache (TTL còn {} giây, Latency: {} ms)",
                    promptName, (cached.expireAtMillis() - now) / 1000, latency);

            String compiled = compileVariables(cached.rawPrompt(), variables);
            return PromptRenderResponse.builder()
                    .promptName(promptName)
                    .renderedPrompt(compiled)
                    .source("IN_MEMORY_CACHE")
                    .executionTimeMs(latency)
                    .timestamp(LocalDateTime.now())
                    .build();
        }

        log.info(">>> [CACHE MISS / EXPIRED] Prompt '{}' không có trong cache hoặc đã hết hạn TTL. Bắt đầu fetch remote...", promptName);

        String rawPrompt;
        String source;

        // -------------------------------------------------------------
        // TẦNG 2 & 3: REMOTE FETCH & DEFENSIVE FALLBACK
        // -------------------------------------------------------------
        try {
            rawPrompt = fetchRemotePromptFromLangfuse(promptName);
            source = "LANGFUSE_REMOTE";

            // Lưu vào In-Memory Cache với TTL quy định (mặc định 60s)
            long expireAt = now + (langfuseConfig.getCacheTtlSeconds() * 1000);
            promptCache.put(promptName, new CacheEntry(rawPrompt, expireAt, source));

            log.info(">>> [TẦNG 2: REMOTE FETCH THÀNH CÔNG] Đã nạp prompt '{}' từ Langfuse Server và lưu cache (TTL: {}s)",
                    promptName, langfuseConfig.getCacheTtlSeconds());

        } catch (Exception ex) {
            // TẦNG 3: DEFENSIVE FALLBACK KHI SERVER OFFLINE HOẶC LỖI KẾT NỐI
            source = "DEFAULT_FALLBACK";
            rawPrompt = DEFAULT_FALLBACK_PROMPT;

            log.warn("⚠️ [TẦNG 3: FALLBACK KÍCH HOẠT] Không thể kết nối tới Langfuse Server ({}: {}). Tự động chuyển sang sử dụng DEFAULT_FALLBACK_PROMPT!",
                    ex.getClass().getSimpleName(), ex.getMessage());

            // Lưu tạm Fallback vào Cache trong thời gian ngắn (10s) để tránh spam kết nối liên tục khi server chết
            promptCache.put(promptName, new CacheEntry(rawPrompt, now + 10000, source));
        }

        // -------------------------------------------------------------
        // TẦNG 4: COMPILE VARIABLES (THAY THẾ BIẾN GIỮ CHỖ {{...}})
        // -------------------------------------------------------------
        String compiledPrompt = compileVariables(rawPrompt, variables);
        long totalLatency = System.currentTimeMillis() - startTime;

        log.debug(">>> [TẦNG 4: COMPILE HOÀN TẤT] Prompt '{}' đã render xong trong {} ms từ nguồn [{}]",
                promptName, totalLatency, source);

        return PromptRenderResponse.builder()
                .promptName(promptName)
                .renderedPrompt(compiledPrompt)
                .source(source)
                .executionTimeMs(totalLatency)
                .timestamp(LocalDateTime.now())
                .build();
    }

    /**
     * Gọi Langfuse REST API lấy Prompt theo tên với nhãn production
     */
    private String fetchRemotePromptFromLangfuse(String promptName) throws Exception {
        String endpoint = String.format("%s/api/public/v2/prompts/%s?label=production",
                langfuseConfig.getHost(), promptName);

        String authString = langfuseConfig.getPublicKey() + ":" + langfuseConfig.getSecretKey();
        String basicAuth = "Basic " + Base64.getEncoder().encodeToString(authString.getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .header("Authorization", basicAuth)
                .header("Accept", "application/json")
                .timeout(Duration.ofMillis(langfuseConfig.getNetworkTimeoutMs()))
                .GET()
                .build();

        log.debug("Calling Langfuse API: {}", endpoint);
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() == 200) {
            JsonNode root = objectMapper.readTree(response.body());
            // Langfuse v2/v3/v4 prompt structure: prompt field or compiled text
            if (root.has("prompt")) {
                JsonNode promptNode = root.get("prompt");
                if (promptNode.isTextual()) {
                    return promptNode.asText();
                } else if (promptNode.isArray()) {
                    // Chat prompt array structure
                    StringBuilder sb = new StringBuilder();
                    for (JsonNode msg : promptNode) {
                        if (msg.has("content")) {
                            sb.append(msg.get("content").asText()).append("\n");
                        }
                    }
                    return sb.toString().trim();
                }
            }
            return response.body();
        } else {
            throw new IllegalStateException("Langfuse API returned HTTP " + response.statusCode() + ": " + response.body());
        }
    }

    /**
     * Thay thế biến giữ chỗ {{variable_name}} bằng giá trị thực tế
     */
    public String compileVariables(String template, Map<String, Object> variables) {
        if (template == null || variables == null || variables.isEmpty()) {
            return template != null ? template : "";
        }

        Matcher matcher = VARIABLE_PATTERN.matcher(template);
        StringBuilder sb = new StringBuilder();

        while (matcher.find()) {
            String varName = matcher.group(1).trim();
            Object value = variables.get(varName);
            String replacement = value != null ? Matcher.quoteReplacement(value.toString()) : "{{" + varName + "}}";
            matcher.appendReplacement(sb, replacement);
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Xóa cache (hỗ trợ kiểm thử và reset runtime)
     */
    public void clearCache() {
        promptCache.clear();
        log.info(">>> Prompt In-Memory Cache cleared successfully!");
    }

    public Map<String, CacheEntry> getCacheStats() {
        return Collections.unmodifiableMap(promptCache);
    }
}
