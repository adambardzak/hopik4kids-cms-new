package cz.hopik4kids.cms.scheduling.service;

import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.scheduling.domain.ShiftNote;
import cz.hopik4kids.cms.scheduling.repository.ShiftNoteRepository;
import cz.hopik4kids.cms.scheduling.web.dto.ShiftSlotDto.ShiftNoteDto;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Notes from PR managers to the trainers of a lesson occurrence ("film the kids from behind"). */
@Service
public class ShiftNoteService {

    private static final int MAX_LEN = 1000;

    private final ShiftNoteRepository notes;
    private final UserRepository users;
    private final AuditService audit;

    public ShiftNoteService(ShiftNoteRepository notes, UserRepository users, AuditService audit) {
        this.notes = notes;
        this.users = users;
        this.audit = audit;
    }

    /** Notes in the range keyed "slotKey|date" (same key shape as the shift slots). */
    @Transactional(readOnly = true)
    public Map<String, List<ShiftNoteDto>> inRange(LocalDate from, LocalDate to) {
        String me = SecurityUtils.currentUserId();
        Map<String, String> names = new HashMap<>();
        Map<String, List<ShiftNoteDto>> out = new HashMap<>();
        for (ShiftNote n : notes.findInRange(from, to)) {
            String name = names.computeIfAbsent(n.getAuthorId(),
                    id -> users.findById(id).map(User::getName).orElse("—"));
            out.computeIfAbsent(n.getSlotKey() + "|" + n.getLessonDate(), k -> new ArrayList<>())
                    .add(new ShiftNoteDto(n.getId(), n.getText(), name, n.getCreatedAt(), n.getAuthorId().equals(me)));
        }
        return out;
    }

    @Transactional
    public void add(String slotKey, LocalDate date, String text) {
        if (slotKey == null || slotKey.isBlank() || date == null) {
            throw ApiException.badRequest("INVALID_SLOT", "Chybí hodina");
        }
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            throw ApiException.badRequest("EMPTY_NOTE", "Poznámka je prázdná");
        }
        if (t.length() > MAX_LEN) {
            throw ApiException.badRequest("NOTE_TOO_LONG", "Poznámka je příliš dlouhá (max " + MAX_LEN + " znaků)");
        }
        ShiftNote n = new ShiftNote();
        n.setSlotKey(slotKey);
        n.setLessonDate(date);
        n.setAuthorId(SecurityUtils.currentUserId());
        n.setText(t);
        notes.save(n);
        audit.record("shift-note.add", "ShiftNote", n.getId(), slotKey + "@" + date);
    }

    @Transactional
    public void delete(String id) {
        ShiftNote n = notes.findById(id).orElseThrow(() -> ApiException.notFound("Poznámka nenalezena"));
        if (!SecurityUtils.isPrivileged() && !n.getAuthorId().equals(SecurityUtils.currentUserId())) {
            throw ApiException.forbidden("FORBIDDEN", "Cizí poznámku smazat nejde");
        }
        notes.delete(n);
        audit.record("shift-note.delete", "ShiftNote", id);
    }
}
