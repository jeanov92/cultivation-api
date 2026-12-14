package com.micultivo.cultivationapi.cultivation;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PracticeDayRepository extends JpaRepository<PracticeDay, UUID> {
}
