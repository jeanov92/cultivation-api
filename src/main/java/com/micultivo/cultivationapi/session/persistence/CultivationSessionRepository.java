package com.micultivo.cultivationapi.session.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CultivationSessionRepository extends JpaRepository<CultivationSession, Long> {
}
