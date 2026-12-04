package com.codemesh.collaboration;
import org.springframework.data.jpa.repository.JpaRepository;
/** Mapping only; revision allocation, retry semantics and retention are owned by the future engine. */
public interface DocumentUpdateRepository extends JpaRepository<DocumentUpdate,DocumentUpdateId> {}
