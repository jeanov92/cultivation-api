package com.micultivo.cultivationapi.backup;

import com.micultivo.cultivationapi.calendar.PlannedRest;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.cultivation.PracticeDay;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record RestorePlan(BackupDocument document, Map<UUID, Cultivation> cultivations, Map<UUID, PracticeDay> days,
                   Map<UUID, SessionDetails> sessions, List<PlannedRest> plans) {
    CultivationSession session(long localId, UUID id, SessionDetails details) {
        return new CultivationSession(localId, id, cultivations.get(details.cultivationId()),
                days.get(details.dayId()), details);
    }
}
