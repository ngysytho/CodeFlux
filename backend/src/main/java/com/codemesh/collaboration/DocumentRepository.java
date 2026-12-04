package com.codemesh.collaboration;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
/** Internal persistence access; no public document write endpoint. */
public interface DocumentRepository extends JpaRepository<Document,UUID> {}
