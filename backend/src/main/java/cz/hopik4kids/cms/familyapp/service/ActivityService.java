package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ActivitySource;
import cz.hopik4kids.cms.familyapp.domain.DailyActivity;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.DailyActivityRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.DailyActivityRequest;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * {@code POST /app/api/activity} (docs/family-app.md §4.2): upserts the phone's daily totals per parent and day,
 * then evaluates the open challenges of that parent's adult profile (docs/app-v2.md §2) in the same transaction,
 * under the household row lock. Without an adult profile the totals are only stored.
 */
@Service
public class ActivityService {

    static final int MAX_DAYS = 31;
    static final int MAX_STEPS_PER_DAY = 100_000;
    static final int MAX_METERS_PER_DAY = 100_000;

    private final AppFamilyRepository families;
    private final DailyActivityRepository activity;
    private final ChallengeEvaluator evaluator;
    private final AppProfileRepository profiles;

    public ActivityService(AppFamilyRepository families, DailyActivityRepository activity, ChallengeEvaluator evaluator,
                           AppProfileRepository profiles) {
        this.families = families;
        this.activity = activity;
        this.evaluator = evaluator;
        this.profiles = profiles;
    }

    @Transactional
    public void upload(FamilyPrincipal p, List<DailyActivityRequest> days) {
        Instant now = Instant.now();
        List<DailyActivity> incoming = validate(days, FamilyTime.today(now));
        if (incoming.isEmpty()) {
            return;
        }
        families.lockById(p.familyId()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));

        Map<LocalDate, DailyActivity> existing = activity
                .findByParentIdAndDateIn(p.parentId(), incoming.stream().map(DailyActivity::getDate).toList())
                .stream().collect(Collectors.toMap(DailyActivity::getDate, Function.identity()));
        for (DailyActivity in : incoming) {
            DailyActivity row = existing.getOrDefault(in.getDate(), in);
            row.setFamilyId(p.familyId());
            row.setParentId(p.parentId());
            row.setSteps(in.getSteps());
            row.setDistanceMeters(in.getDistanceMeters());
            row.setSource(in.getSource());
            activity.save(row);
        }
        activity.flush();
        // The phone's totals count for its owner's adult profile only (docs/app-v2.md §1).
        profiles.findByParentId(p.parentId()).ifPresent(adult -> evaluator.evaluateOpen(adult, now));
    }

    static List<DailyActivity> validate(List<DailyActivityRequest> days, LocalDate today) {
        if (days == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        if (days.size() > MAX_DAYS) {
            throw ApiException.badRequest("TOO_MANY_DAYS", "Najednou jde poslat nejvýš " + MAX_DAYS + " dní");
        }
        LocalDate oldest = today.minusDays(MAX_DAYS);
        Set<LocalDate> seen = new HashSet<>();
        List<DailyActivity> out = new ArrayList<>();
        for (DailyActivityRequest d : days) {
            if (d == null) {
                throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
            }
            LocalDate date;
            try {
                date = LocalDate.parse(d.date() == null ? "" : d.date());
            } catch (DateTimeParseException e) {
                throw ApiException.badRequest("INVALID_DATE", "Neplatné datum: " + d.date());
            }
            if (date.isAfter(today)) {
                throw ApiException.badRequest("FUTURE_DATE", "Data z budoucnosti nejdou nahrát");
            }
            if (date.isBefore(oldest)) {
                throw ApiException.badRequest("DATE_TOO_OLD", "Nahrát jde jen posledních " + MAX_DAYS + " dní");
            }
            if (!seen.add(date)) {
                throw ApiException.badRequest("DUPLICATE_DATE", "Den " + date + " je v datech dvakrát");
            }
            int steps = bounded(d.steps(), MAX_STEPS_PER_DAY, "steps");
            int meters = bounded(d.distanceMeters(), MAX_METERS_PER_DAY, "distanceMeters");
            ActivitySource source = switch (d.source() == null ? "" : d.source().toLowerCase(Locale.ROOT)) {
                case "healthkit" -> ActivitySource.HEALTHKIT;
                case "health_connect" -> ActivitySource.HEALTH_CONNECT;
                default -> throw ApiException.badRequest("INVALID_SOURCE", "Neplatný zdroj dat");
            };
            DailyActivity a = new DailyActivity();
            a.setDate(date);
            a.setSteps(steps);
            a.setDistanceMeters(meters);
            a.setSource(source);
            out.add(a);
        }
        return out;
    }

    private static int bounded(Double value, int max, String field) {
        if (value == null || value.isNaN() || value < 0 || value > max) {
            throw ApiException.badRequest("INVALID_" + field.toUpperCase(Locale.ROOT),
                    field + " musí být mezi 0 a " + max);
        }
        return (int) Math.round(value);
    }
}
