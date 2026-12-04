package com.codemesh.common.security;
import com.codemesh.common.error.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.interfaces.*;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.core.io.Resource;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
@Configuration
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean JwtEncoder jwtEncoder(@Value("${codemesh.jwt.private-key}") Resource privateKey,
                               @Value("${codemesh.jwt.public-key}") Resource publicKey) throws Exception {
        RSAPrivateKey priv; RSAPublicKey pub;
        try (var in = privateKey.getInputStream()) { priv = RsaKeyConverters.pkcs8().convert(in); }
        try (var in = publicKey.getInputStream()) { pub = RsaKeyConverters.x509().convert(in); }
        if (!priv.getModulus().equals(pub.getModulus()) || pub.getModulus().bitLength() < 2048)
            throw new IllegalStateException("JWT keys must be a matching RSA pair of at least 2048 bits");
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(new RSAKey.Builder(pub).privateKey(priv).keyID("codemesh").build())));
    }
    @Bean JwtDecoder jwtDecoder(@Value("${codemesh.jwt.public-key}") Resource publicKey,
            @Value("${codemesh.jwt.issuer}") String issuer, @Value("${codemesh.jwt.audience}") String audience) throws Exception {
        RSAPublicKey pub;
        try (var in = publicKey.getInputStream()) { pub = RsaKeyConverters.x509().convert(in); }
        var decoder = NimbusJwtDecoder.withPublicKey(pub).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        OAuth2TokenValidator<Jwt> claims = jwt -> {
            try {
                UUID.fromString(jwt.getSubject());
                if (jwt.getExpiresAt() != null && jwt.getIssuedAt() != null && jwt.getAudience().contains(audience))
                    return OAuth2TokenValidatorResult.success();
            } catch (RuntimeException ignored) { /* invalid subject */ }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),
            new JwtIssuerValidator(issuer), claims));
        return decoder;
    }
    @Bean SecurityFilterChain security(HttpSecurity http, ObjectMapper mapper,
            @Value("${codemesh.auth.requests-per-minute}") int authLimit) throws Exception {
        return http.csrf(csrf -> csrf.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c -> c.disable()).formLogin(c -> c.disable()).httpBasic(c -> c.disable())
            .authorizeHttpRequests(a -> a
                .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/actuator/health", "/error").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> {
                res.setStatus(401); res.setContentType("application/json");
                mapper.writeValue(res.getOutputStream(), new ApiError("UNAUTHORIZED", "Authentication required"));
            }).accessDeniedHandler((req,res,ex) -> {
                res.setStatus(403); res.setContentType("application/json");
                mapper.writeValue(res.getOutputStream(), new ApiError("FORBIDDEN", "Access denied"));
            }))
            .oauth2ResourceServer(o -> o.jwt(j -> {}).authenticationEntryPoint((req,res,ex) -> {
                res.setStatus(401); res.setContentType("application/json");
                mapper.writeValue(res.getOutputStream(), new ApiError("UNAUTHORIZED", "Invalid or expired token"));
            }))
            .addFilterBefore(new AuthRateLimitFilter(authLimit, mapper), BearerTokenAuthenticationFilter.class).build();
    }
}
