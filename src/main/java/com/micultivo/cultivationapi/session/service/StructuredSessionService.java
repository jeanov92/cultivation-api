package com.micultivo.cultivationapi.session.service;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.micultivo.cultivationapi.cultivation.CatalogService;
import com.micultivo.cultivationapi.cultivation.PracticeDay;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import com.micultivo.cultivationapi.session.persistence.CultivationSessionRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StructuredSessionService {
    private final CultivationSessionRepository sessions;
    private final RecordIdentities identities;
    private final CatalogService catalog;
    private final ObjectMapper mapper;
    private final boolean legacyCompatibility;

    public StructuredSessionService(CultivationSessionRepository sessions, RecordIdentities identities,
                                    CatalogService catalog, ObjectMapper mapper,
                                    @Value("${cultivation.legacy-compatibility:true}") boolean legacyCompatibility) {
        this.sessions = sessions;
        this.identities = identities;
        this.catalog = catalog;
        this.mapper = mapper;
        this.legacyCompatibility = legacyCompatibility;
    }

    public record View(UUID id, long version, @JsonUnwrapped SessionDetails details,
                       Integer resolvedEffectiveMinutes, String effectiveOrigin, String effectiveQuality,
                       List<String> warnings) {
        static View of(CultivationSession session) {
            var time = session.time();
            return new View(session.publicId(), session.version(), session.details(), time.resolvedEffectiveMinutes(),
                    time.effectiveOrigin(), time.effectiveQuality(session.meta()), session.warnings());
        }
    }

    public List<View> list() {
        return sessions.findAll(Sort.by("id")).stream().map(View::of).toList();
    }

    public View get(UUID id) {
        return View.of(require(id));
    }

    @Transactional
    public View create(SessionDetails details) {
        validateQuality(details);
        var session = new CultivationSession(identities.nextSessionId(), identities.register("session"),
                catalog.require(details.cultivationId()), day(details), details);
        return save(session);
    }

    @Transactional
    public View replace(UUID id, long version, SessionDetails details) {
        var session = requireVersion(id, version);
        if (details.meta() == null && (session.meta().quality() != null || session.meta().reference() != null
                || !"manual".equals(session.meta().source()))) {
            throw DomainException.conflict("Include provenance explicitly when replacing this session.");
        }
        validateQuality(details);
        session.replace(catalog.require(details.cultivationId()), day(details), details);
        return save(session);
    }

    @Transactional
    public void delete(UUID id, long version) {
        var session = requireVersion(id, version);
        identities.retire(id);
        sessions.delete(session);
    }

    private View save(CultivationSession session) {
        if (legacyCompatibility && (session.getDate() == null || session.getActivity().isBlank()
                || session.getDurationInMinutes() == null || session.getDurationInMinutes() <= 0
                || "planned".equals(session.details().status()))) {
            throw DomainException.conflict("The current UI needs a date, an activity and positive minutes. It cannot display planned sessions.");
        }
        return View.of(sessions.saveAndFlush(session));
    }

    private PracticeDay day(SessionDetails details) {
        return details.dayId() == null ? null : catalog.requireDay(details.dayId());
    }

    private CultivationSession require(UUID id) {
        return sessions.findByPublicId(id).orElseThrow(() -> DomainException.missing("Session"));
    }

    private CultivationSession requireVersion(UUID id, long version) {
        var session = require(id);
        if (session.version() != version) throw DomainException.conflict("Reload the current session version.");
        return session;
    }

    private void validateQuality(SessionDetails details) {
        if (details.meta() == null || details.meta().quality() == null) return;
        JsonNode data = mapper.valueToTree(details);
        details.meta().quality().forEach((path, quality) -> {
            if (!path.startsWith("/") || path.startsWith("/meta/") || path.equals("/cultivationId")
                    || path.equals("/dayId") || !data.at(path).isValueNode() || data.at(path).isNull()
                    || !Set.of("exact", "estimated", "inferred").contains(quality)) {
                throw new DomainException("INVALID_QUALITY", "Precision must identify an existing scalar value.");
            }
        });
    }
}
