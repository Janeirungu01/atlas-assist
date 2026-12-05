package com.atlas.assist.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;
import java.util.UUID;

@ConfigurationProperties(prefix = "atlas.security")
public record TenantTokensProperties(Map<UUID, String> tokens) {
    public TenantTokensProperties {
        tokens = tokens == null ? Map.of() : Map.copyOf(tokens);
    }
}