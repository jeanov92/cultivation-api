package com.micultivo.cultivationapi.session.service;

import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.cultivation.CultivationRepository;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import com.micultivo.cultivationapi.error.DuplicateSessionException;
import com.micultivo.cultivationapi.error.SessionNotFoundException;
import com.micultivo.cultivationapi.session.api.CreateSessionRequest;
import com.micultivo.cultivationapi.session.api.PatchSessionRequest;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.api.SessionResponse;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import com.micultivo.cultivationapi.session.persistence.CultivationSessionRepository;
import com.micultivo.cultivationapi.session.persistence.SessionActivity;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CultivationSessionService {
    private final CultivationSessionRepository repository;
    private final CultivationRepository cultivations;
    private final RecordIdentities identities;

    public CultivationSessionService(CultivationSessionRepository repository, CultivationRepository cultivations,
                                     RecordIdentities identities) {
        this.repository = repository;
        this.cultivations = cultivations;
        this.identities = identities;
    }

    @Transactional
    public SessionResponse create(CreateSessionRequest request) {
        Cultivation cultivation = resolve(request.cultivation());
        SessionDetails details = new SessionDetails(cultivation.id(), null, null, request.date(),
                null, null, null, request.durationInMinutes(), null, null, null,
                List.of(new SessionActivity(request.activity())), null, request.notes(),
                new Metadata("legacy-api", null, null));
        var session = new CultivationSession(identities.nextSessionId(), identities.register("session"),
                cultivation, null, details);
        checkLegacyDuplicate(session);
        return toResponse(repository.saveAndFlush(session));
    }

    public List<SessionResponse> findAll() {
        return repository.findAll(Sort.by("id")).stream().map(this::toResponse).toList();
    }

    public SessionResponse findById(long id) {
        return toResponse(requireSession(id));
    }

    @Transactional
    public SessionResponse patch(long id, PatchSessionRequest request) {
        CultivationSession session = requireSession(id);
        Cultivation target = request.cultivation() == null || request.cultivation().equals(session.getCultivation())
                ? session.cultivation() : resolve(request.cultivation());
        session.editLegacy(target, request.activity(), request.date(), request.durationInMinutes(), request.notes());
        if (request.activity() != null || request.date() != null || request.cultivation() != null) {
            checkLegacyDuplicate(session);
        }
        return toResponse(repository.saveAndFlush(session));
    }

    @Transactional
    public void delete(long id) {
        CultivationSession session = requireSession(id);
        identities.retire(session.publicId());
        repository.delete(session);
    }

    private Cultivation resolve(String name) {
        var matches = cultivations.findByName(name);
        if (matches.size() > 1) throw DomainException.conflict("Ambiguous name. Use the cultivation UUID.");
        if (!matches.isEmpty()) return matches.getFirst();
        return cultivations.save(new Cultivation(identities.register("cultivation"),
                Cultivation.Profile.named(name), new Metadata("legacy-api", null, null)));
    }

    // Only the legacy API promises a conflict for the same name, activity and date.
    private void checkLegacyDuplicate(CultivationSession session) {
        var matches = repository.findByCultivationIdAndDate(session.cultivation().id(), session.getDate());
        if (matches.stream().anyMatch(other -> !other.getId().equals(session.getId())
                && other.getActivity().equals(session.getActivity()))) {
            throw new DuplicateSessionException(null);
        }
    }

    private CultivationSession requireSession(long id) {
        return repository.findById(id).orElseThrow(() -> new SessionNotFoundException(id));
    }

    private SessionResponse toResponse(CultivationSession session) {
        if ("planned".equals(session.details().status()) || session.getDate() == null || session.getActivity().isBlank()
                || session.getDurationInMinutes() == null || session.getDurationInMinutes() <= 0) {
            throw DomainException.conflict("The legacy format cannot represent this session. Use /api/v2/sessions.");
        }
        return new SessionResponse(session.getId(), session.getCultivation(), session.getActivity(),
                session.getDate(), session.getDurationInMinutes(), session.getNotes());
    }
}
