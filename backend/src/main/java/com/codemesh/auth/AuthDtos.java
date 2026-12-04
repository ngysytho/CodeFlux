package com.codemesh.auth;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;
public final class AuthDtos {
    private AuthDtos() {}
    public record Register(@NotBlank @Size(max=100) String username,
                           @NotBlank @Email @Size(max=255) String email,
                           @NotNull @Size(min=8,max=72) String password) {
        public Register {
            if (username!=null) username=AuthService.normalize(username);
            if (email!=null) email=AuthService.normalize(email);
        }
    }
    public record Login(@NotBlank @Email @Size(max=255) String email,
                        @NotNull @Size(min=1,max=72) String password) {
        public Login { if (email!=null) email=AuthService.normalize(email); }
    }
    public record Profile(UUID id, String username, String email, Instant createdAt) {
        public static Profile from(User u) { return new Profile(u.id,u.username,u.email,u.createdAt); }
    }
    public record Token(String accessToken, String tokenType, long expiresIn) {}
}
