package com.micultivo.cultivationapi.session.service;

import com.micultivo.cultivationapi.error.DuplicateSessionException;
import com.micultivo.cultivationapi.error.SessionNotFoundException;
import com.micultivo.cultivationapi.session.api.CreateSessionRequest;
import com.micultivo.cultivationapi.session.api.PatchSessionRequest;
import com.micultivo.cultivationapi.session.api.SessionResponse;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import com.micultivo.cultivationapi.session.persistence.CultivationSessionRepository;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CultivationSessionService {
    private final CultivationSessionRepository repository;

    public CultivationSessionService(CultivationSessionRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public SessionResponse create(CreateSessionRequest request) {
        CultivationSession session = new CultivationSession(request.cultivation(), request.activity(),
                request.date(), request.durationInMinutes(), request.notes());
        return toResponse(save(session));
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
        String notes = request.notes();
        session.update(
                Objects.requireNonNullElse(request.cultivation(), session.getCultivation()),
                Objects.requireNonNullElse(request.activity(), session.getActivity()),
                Objects.requireNonNullElse(request.date(), session.getDate()),
                Objects.requireNonNullElse(request.durationInMinutes(), session.getDurationInMinutes()),
                notes == null || notes.isBlank() ? session.getNotes() : notes);
        return toResponse(save(session));
    }

    @Transactional
    public void delete(long id) {
        repository.delete(requireSession(id));
    }

    private CultivationSession requireSession(long id) {
        return repository.findById(id).orElseThrow(() -> new SessionNotFoundException(id));
    }

    private CultivationSession save(CultivationSession session) {
        try {
            return repository.saveAndFlush(session);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && violation.getConstraintName() != null
                    && violation.getConstraintName().toLowerCase(Locale.ROOT).contains("uk_session_identity")) {
                throw new DuplicateSessionException(exception);
            }
            throw exception;
        }
    }

    private SessionResponse toResponse(CultivationSession session) {
        return new SessionResponse(session.getId(), session.getCultivation(), session.getActivity(),
                session.getDate(), session.getDurationInMinutes(), session.getNotes());
    }
}
