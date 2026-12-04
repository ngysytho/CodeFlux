package com.codemesh.auth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1")
public class AuthController {
    private final AuthService auth;
    public AuthController(AuthService auth) { this.auth=auth; }
    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements @Operation(summary="Register a user")
    public AuthDtos.Profile register(@Valid @RequestBody AuthDtos.Register body) { return auth.register(body); }
    @PostMapping("/auth/login") @SecurityRequirements @Operation(summary="Obtain an RS256 access token")
    public AuthDtos.Token login(@Valid @RequestBody AuthDtos.Login body) { return auth.login(body); }
    @GetMapping("/me") @Operation(summary="Read current profile")
    public AuthDtos.Profile me(@AuthenticationPrincipal Jwt jwt) { return auth.profile(UUID.fromString(jwt.getSubject())); }
}
