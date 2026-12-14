package com.micultivo.cultivationapi.session.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.micultivo.cultivationapi.error.SessionNotFoundException;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.persistence.SessionActivity;
import java.util.List;
import java.util.UUID;
import com.micultivo.cultivationapi.session.api.PatchSessionRequest;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import com.micultivo.cultivationapi.session.persistence.CultivationSessionRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CultivationSessionServiceTest {
    @Mock
    private CultivationSessionRepository repository;

    @Mock
    private RecordIdentities identities;

    @InjectMocks
    private CultivationSessionService service;

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", " \t "})
    void patchPreservesNotesAndOmittedFields(String notes) {
        LocalDate date = LocalDate.of(2030, 1, 1);
        Cultivation cultivation = new Cultivation(UUID.randomUUID(), Cultivation.Profile.named("Learning"), Metadata.manual());
        var details = new SessionDetails(cultivation.id(), null, null, date, null, null, null, 20,
                null, null, null, List.of(new SessionActivity("Reading")), null, "Keep this", Metadata.manual());
        CultivationSession existing = new CultivationSession(1L, UUID.randomUUID(), cultivation, null, details);
        when(repository.findById(1L)).thenReturn(Optional.of(existing));
        when(repository.saveAndFlush(any(CultivationSession.class))).thenReturn(existing);

        var updated = service.patch(1L, new PatchSessionRequest(null, null, null, 30, notes));

        assertThat(updated.cultivation()).isEqualTo("Learning");
        assertThat(updated.activity()).isEqualTo("Reading");
        assertThat(updated.date()).isEqualTo(date);
        assertThat(updated.durationInMinutes()).isEqualTo(30);
        assertThat(updated.notes()).isEqualTo("Keep this");
        verify(repository).saveAndFlush(existing);
    }

    @Test
    void missingSessionFailsForEachOperationOnAnExistingSession() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L)).isInstanceOf(SessionNotFoundException.class);
        assertThatThrownBy(() -> service.patch(99L, new PatchSessionRequest(null, null, null, 10, null)))
                .isInstanceOf(SessionNotFoundException.class);
        assertThatThrownBy(() -> service.delete(99L)).isInstanceOf(SessionNotFoundException.class);
    }
}
