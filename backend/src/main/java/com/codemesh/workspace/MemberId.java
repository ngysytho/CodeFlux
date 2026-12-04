package com.codemesh.workspace;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.*;
@Embeddable
public class MemberId implements Serializable {
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    @Column(name="user_id",nullable=false) public UUID userId;
    protected MemberId() {}
    public MemberId(UUID workspaceId,UUID userId) { this.workspaceId=workspaceId;this.userId=userId; }
    @Override public boolean equals(Object o) { return o instanceof MemberId m && Objects.equals(workspaceId,m.workspaceId) && Objects.equals(userId,m.userId); }
    @Override public int hashCode() { return Objects.hash(workspaceId,userId); }
}
