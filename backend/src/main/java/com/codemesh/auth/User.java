package com.codemesh.auth;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="users")
public class User {
    @Id public UUID id;
    @Column(nullable=false,length=100) public String username;
    @Column(nullable=false,length=255) public String email;
    @Column(name="password_hash",nullable=false,columnDefinition="text") public String passwordHash;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    protected User() {}
    public User(String username, String email, String hash) {
        this.id=UUID.randomUUID(); this.username=username; this.email=email; this.passwordHash=hash; this.createdAt=Instant.now();
    }
}
