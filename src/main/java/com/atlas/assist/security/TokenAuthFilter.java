package com.atlas.assist.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class TokenAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final Map<UUID, String> tokens; // tenantId -> bearerToken

    public TokenAuthFilter(Map<UUID, String> tokens) {
        this.tokens = tokens == null ? Map.of() : Map.copyOf(tokens);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String presented = header.substring(BEARER_PREFIX.length()).trim();
            resolveTenant(presented).ifPresent(tenantId -> {
                var auth = new UsernamePasswordAuthenticationToken(
                        tenantId, null, List.of(new SimpleGrantedAuthority("ROLE_AGENT")));
                SecurityContextHolder.getContext().setAuthentication(auth);
                MDC.put("tenantId", tenantId.toString());
            });
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
            MDC.remove("tenantId");
        }
    }

    private Optional<UUID> resolveTenant(String presented) {
        if (presented.isBlank()) {
            return Optional.empty();
        }
        byte[] presentedBytes = presented.getBytes(StandardCharsets.UTF_8);
        return tokens.entrySet().stream()
                .filter(e -> e.getValue() != null && !e.getValue().isBlank() &&
                        MessageDigest.isEqual(presentedBytes, e.getValue().getBytes(StandardCharsets.UTF_8)))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}