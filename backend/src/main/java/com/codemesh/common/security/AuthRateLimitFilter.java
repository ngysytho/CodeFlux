package com.codemesh.common.security;
import com.codemesh.common.error.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.web.filter.OncePerRequestFilter;
/** Bounded, ephemeral, per-instance limiter. Never trusts forwarded client IP headers. */
final class AuthRateLimitFilter extends OncePerRequestFilter {
    private record Window(long minute, int count) {}
    private final Map<String, Window> windows = new HashMap<>();
    private final int limit;
    private final ObjectMapper mapper;
    AuthRateLimitFilter(int limit, ObjectMapper mapper) {
        if (limit < 1) throw new IllegalArgumentException("Auth rate limit must be positive");
        this.limit = limit; this.mapper = mapper;
    }
    private synchronized boolean allow(String ip) {
        long minute = System.currentTimeMillis() / 60_000;
        windows.entrySet().removeIf(e -> e.getValue().minute() != minute);
        Window w = windows.get(ip);
        if (w == null && windows.size() >= 10_000) return false;
        if (w != null && w.count() >= limit) return false;
        windows.put(ip, new Window(minute, w == null ? 1 : w.count() + 1));
        return true;
    }
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI().substring(req.getContextPath().length());
        if (req.getMethod().equals("POST") && (path.equals("/api/v1/auth/register") || path.equals("/api/v1/auth/login"))
                && !allow(req.getRemoteAddr())) {
            res.setStatus(429); res.setHeader("Retry-After", "60"); res.setContentType("application/json");
            mapper.writeValue(res.getOutputStream(), new ApiError("RATE_LIMITED", "Too many authentication requests"));
            return;
        }
        chain.doFilter(req,res);
    }
}
