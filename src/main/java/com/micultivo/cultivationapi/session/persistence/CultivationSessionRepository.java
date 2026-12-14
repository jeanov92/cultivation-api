package com.micultivo.cultivationapi.session.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CultivationSessionRepository extends JpaRepository<CultivationSession, Long> {
    Optional<CultivationSession> findByPublicId(UUID publicId);
    List<CultivationSession> findByCultivationIdAndDate(UUID cultivationId, LocalDate date);
}
