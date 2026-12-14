package com.micultivo.cultivationapi.cultivation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CultivationRepository extends JpaRepository<Cultivation, UUID> {
    List<Cultivation> findByName(String name);
}
