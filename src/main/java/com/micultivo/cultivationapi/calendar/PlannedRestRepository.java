package com.micultivo.cultivationapi.calendar;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlannedRestRepository extends JpaRepository<PlannedRest, UUID> {
    Optional<PlannedRest> findByRequestKey(String key);
    boolean existsByTargetDateAndCultivationIdAndCancelledAtIsNull(LocalDate date, UUID cultivationId);
}
