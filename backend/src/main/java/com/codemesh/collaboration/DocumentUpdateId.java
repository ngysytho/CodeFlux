package com.codemesh.collaboration;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.*;
@Embeddable
public class DocumentUpdateId implements Serializable {
    @Column(name="file_id",nullable=false) public UUID fileId;
    @Column(nullable=false) public long revision;
    public DocumentUpdateId() {}
    public DocumentUpdateId(UUID fileId,long revision) { this.fileId=fileId;this.revision=revision; }
    @Override public boolean equals(Object value) {
        return value instanceof DocumentUpdateId other && Objects.equals(fileId,other.fileId) && revision==other.revision;
    }
    @Override public int hashCode() { return Objects.hash(fileId,revision); }
}
