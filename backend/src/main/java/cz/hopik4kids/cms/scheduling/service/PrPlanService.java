package cz.hopik4kids.cms.scheduling.service;

import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.scheduling.domain.PrPlanItem;
import cz.hopik4kids.cms.scheduling.repository.PrPlanItemRepository;
import cz.hopik4kids.cms.scheduling.web.dto.ShiftSlotDto;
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
import java.util.Set;

/**
 * The PR managers' own week planner: free cards per day (reel, story, post...) in colours they
 * choose, next to the lessons a PR manager has committed to film (taken from the shifts).
 */
@Service
public class PrPlanService {

    static final Set<String> COLORS = Set.of("blue", "yellow", "red", "green", "purple", "orange", "pink", "gray");

    public record ItemDto(String id, LocalDate date, String title, String note, String color, boolean done,
                          String authorName) {}

    public record ShiftDto(LocalDate date, String startTime, String endTime, String programName,
                           String locationName, String personName) {}

    public record PlanDto(List<ItemDto> items, List<ShiftDto> shifts) {}

    public record ItemRequest(LocalDate date, String title, String note, String color, Boolean done) {}

    private final PrPlanItemRepository items;
    private final ShiftSignupService shifts;
    private final UserRepository users;
    private final AuditService audit;

    public PrPlanService(PrPlanItemRepository items, ShiftSignupService shifts, UserRepository users,
                         AuditService audit) {
        this.items = items;
        this.shifts = shifts;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PlanDto week(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || from.plusDays(62).isBefore(to)) {
            throw ApiException.badRequest("INVALID_RANGE", "Neplatné datumové rozmezí");
        }
        Map<String, String> names = new HashMap<>();
        List<ItemDto> list = new ArrayList<>();
        for (PrPlanItem i : items.findInRange(from, to)) {
            String author = i.getAuthorId() == null ? null : names.computeIfAbsent(i.getAuthorId(),
                    id -> users.findById(id).map(User::getName).orElse(null));
            list.add(new ItemDto(i.getId(), i.getPlanDate(), i.getTitle(), i.getNote(), i.getColor(),
                    i.isDone(), author));
        }
        List<ShiftDto> filming = new ArrayList<>();
        for (ShiftSlotDto s : shifts.openSlots(from, to)) {
            for (var p : s.signups()) {
                if ("FILMING".equals(p.kind()) && "APPROVED".equals(p.status())) {
                    filming.add(new ShiftDto(s.date(), s.startTime(), s.endTime(), s.programName(),
                            s.locationName(), p.trainerName()));
                }
            }
        }
        return new PlanDto(list, filming);
    }

    private static String color(String c) {
        String v = c == null ? "blue" : c.trim().toLowerCase();
        if (!COLORS.contains(v)) {
            throw ApiException.badRequest("INVALID_COLOR", "Neplatná barva");
        }
        return v;
    }

    private static String title(String t) {
        String v = t == null ? "" : t.trim();
        if (v.isEmpty()) {
            throw ApiException.badRequest("EMPTY_TITLE", "Název nesmí být prázdný");
        }
        if (v.length() > 200) {
            throw ApiException.badRequest("TITLE_TOO_LONG", "Název je příliš dlouhý");
        }
        return v;
    }

    @Transactional
    public void create(ItemRequest req) {
        if (req.date() == null) {
            throw ApiException.badRequest("INVALID_DATE", "Chybí datum");
        }
        PrPlanItem i = new PrPlanItem();
        i.setPlanDate(req.date());
        i.setTitle(title(req.title()));
        i.setNote(blankToNull(req.note()));
        i.setColor(color(req.color()));
        i.setAuthorId(SecurityUtils.currentUserId());
        items.save(i);
        audit.record("pr-plan.create", "PrPlanItem", i.getId());
    }

    @Transactional
    public void update(String id, ItemRequest req) {
        PrPlanItem i = items.findById(id).orElseThrow(() -> ApiException.notFound("Položka nenalezena"));
        if (req.date() != null) i.setPlanDate(req.date());
        if (req.title() != null) i.setTitle(title(req.title()));
        if (req.note() != null) i.setNote(blankToNull(req.note()));
        if (req.color() != null) i.setColor(color(req.color()));
        if (req.done() != null) i.setDone(req.done());
        items.save(i);
        audit.record("pr-plan.update", "PrPlanItem", id);
    }

    @Transactional
    public void delete(String id) {
        PrPlanItem i = items.findById(id).orElseThrow(() -> ApiException.notFound("Položka nenalezena"));
        items.delete(i);
        audit.record("pr-plan.delete", "PrPlanItem", id);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
