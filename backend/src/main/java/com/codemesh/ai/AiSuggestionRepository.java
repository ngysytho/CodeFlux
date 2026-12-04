package com.codemesh.ai;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
/** Internal persistence access only; no suggestion REST API in this handoff. */
public interface AiSuggestionRepository extends JpaRepository<AiSuggestion,UUID> {}
