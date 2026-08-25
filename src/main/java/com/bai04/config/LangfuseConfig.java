package com.bai04.config;

import com.langfuse.client.LangfuseClient;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Slf4j
@Getter
@Configuration
public class LangfuseConfig {

    @Value("${langfuse.host:http://localhost:3000}")
    private String host;

    @Value("${langfuse.public-key:pk-lf-local}")
    private String publicKey;

    @Value("${langfuse.secret-key:sk-lf-local-secret}")
    private String secretKey;

    @Value("${langfuse.cache.ttl-seconds:60}")
    private long cacheTtlSeconds;

    @Value("${langfuse.network.timeout-ms:3000}")
    private long networkTimeoutMs;

    @Bean
    public LangfuseClient langfuseClient() {
        log.info(">>> Initializing LangfuseClient with Host: {}, PublicKey: {}", host, publicKey);
        try {
            return LangfuseClient.builder()
                    .url(host)
                    .credentials(publicKey, secretKey)
                    .build();
        } catch (Exception e) {
            log.warn(">>> Could not instantiate official LangfuseClient, fallback mode enabled: {}", e.getMessage());
            return null;
        }
    }
}
