package com.micultivo.cultivationapi.domain;

import com.micultivo.cultivationapi.cultivation.CatalogService;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.service.StructuredSessionService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "cultivation.legacy-compatibility=false")
@ActiveProfiles("test")
class PartialSessionIntegrationTest {
    private final CatalogService catalog;
    private final StructuredSessionService sessions;

    @Autowired
    PartialSessionIntegrationTest(CatalogService catalog, StructuredSessionService sessions) {
        this.catalog = catalog;
        this.sessions = sessions;
    }

    @Test
    void keepsUnknownsAndExplicitEffectiveTimeAcrossTransactions() {
        UUID id = catalog.create(Cultivation.Profile.named("Test")).id();
        var note = new SessionDetails(id, null, null, null, null, null, null,
                null, null, null, null, null, null, "Only a note", null);
        var saved = sessions.get(sessions.create(note).id());
        assertThat(saved.details().date()).isNull();
        assertThat(saved.resolvedEffectiveMinutes()).isNull();
        var effective = new SessionDetails(id, null, "completed", null, null, null, null,
                null, null, 30, null, null, null, "Only a note", new Metadata("test", null, null));
        sessions.replace(saved.id(), saved.version(), effective);
        var updated = sessions.get(saved.id());
        assertThat(updated.details().totalMinutes()).isNull();
        assertThat(updated.details().breakMinutes()).isNull();
        assertThat(updated.resolvedEffectiveMinutes()).isEqualTo(30);
        assertThat(updated.effectiveOrigin()).isEqualTo("reported");
        assertThatThrownBy(() -> sessions.replace(saved.id(), updated.version(), note))
                .isInstanceOf(DomainException.class);
    }
}
