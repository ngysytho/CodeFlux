package com.codemesh.common.security;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.mock.web.*;
class AuthRateLimitFilterTest {
    @Test void throttlesAuthOnlyAndDoesNotTrustForwardedIp() throws Exception {
        var filter=new AuthRateLimitFilter(1,new ObjectMapper().findAndRegisterModules());
        FilterChain chain=(request,response) -> ((jakarta.servlet.http.HttpServletResponse)response).setStatus(204);
        var first=new MockHttpServletRequest("POST","/api/v1/auth/login");first.setServletPath("/api/v1/auth/login");
        first.setRemoteAddr("127.0.0.1");var response=new MockHttpServletResponse();filter.doFilter(first,response,chain);assertEquals(204,response.getStatus());
        var second=new MockHttpServletRequest("POST","/api/v1/auth/register");second.setServletPath("/api/v1/auth/register");
        second.setRemoteAddr("127.0.0.1");second.addHeader("X-Forwarded-For","1.2.3.4");
        response=new MockHttpServletResponse();filter.doFilter(second,response,chain);assertEquals(429,response.getStatus());
        var read=new MockHttpServletRequest("GET","/api/v1/me");read.setServletPath("/api/v1/me");
        response=new MockHttpServletResponse();filter.doFilter(read,response,chain);assertEquals(204,response.getStatus());
    }
}
