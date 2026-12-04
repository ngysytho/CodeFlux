package com.codemesh.auth;
import com.codemesh.common.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final String issuer, audience, dummyHash;
    private final Duration ttl;
    public AuthService(UserRepository users, PasswordEncoder passwords, JwtEncoder encoder,
            @Value("${codemesh.jwt.issuer}") String issuer, @Value("${codemesh.jwt.audience}") String audience,
            @Value("${codemesh.jwt.ttl-seconds}") long ttlSeconds) {
        this.users=users; this.passwords=passwords; this.encoder=encoder; this.issuer=issuer; this.audience=audience; this.ttl=Duration.ofSeconds(ttlSeconds);
        if (ttlSeconds < 1) throw new IllegalArgumentException("JWT lifetime must be positive");
        this.dummyHash=passwords.encode(UUID.randomUUID().toString());
    }
    public static String normalize(String value) { return value.strip().toLowerCase(Locale.ROOT); }
    private void checkBytes(String value) {
        if (value.getBytes(StandardCharsets.UTF_8).length > 72) throw ApiException.badRequest("Password exceeds BCrypt's 72-byte limit");
    }
    @Transactional(timeout=10)
    public AuthDtos.Profile register(AuthDtos.Register request) {
        checkBytes(request.password());
        String username=normalize(request.username()), email=normalize(request.email());
        if (!username.matches("[a-z0-9_.-]{1,100}")) throw ApiException.badRequest("Invalid username");
        return AuthDtos.Profile.from(users.saveAndFlush(new User(username,email,passwords.encode(request.password()))));
    }
    @Transactional(readOnly=true)
    public AuthDtos.Token login(AuthDtos.Login request) {
        checkBytes(request.password());
        User user=users.findByEmail(normalize(request.email())).orElse(null);
        boolean matches=passwords.matches(request.password(),user == null ? dummyHash : user.passwordHash);
        if (user == null || !matches) throw new ApiException(HttpStatus.UNAUTHORIZED,"INVALID_CREDENTIALS","Invalid credentials");
        Instant now=Instant.now();
        var claims=JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(user.id.toString())
            .issuedAt(now).expiresAt(now.plus(ttl)).build();
        String token=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims)).getTokenValue();
        return new AuthDtos.Token(token,"Bearer",ttl.toSeconds());
    }
    @Transactional(readOnly=true)
    public AuthDtos.Profile profile(UUID id) { return AuthDtos.Profile.from(users.findById(id).orElseThrow(ApiException::notFound)); }
}
