package com.codemesh.workspace;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="workspace_members")
public class Membership {
    public enum Role { OWNER, EDITOR, VIEWER }
    @EmbeddedId public MemberId id;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) public Role role;
    @Column(name="joined_at",nullable=false) public Instant joinedAt;
    protected Membership() {}
    public Membership(UUID workspaceId,UUID userId,Role role) {
        this.id=new MemberId(workspaceId,userId);this.role=role;this.joinedAt=Instant.now();
    }
}
