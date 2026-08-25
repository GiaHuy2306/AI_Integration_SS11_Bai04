package com.bai04.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromptRenderResponse {
    private String promptName;
    private String renderedPrompt;
    private String source; // "IN_MEMORY_CACHE", "LANGFUSE_REMOTE", "DEFAULT_FALLBACK"
    private long executionTimeMs;
    private LocalDateTime timestamp;
}
