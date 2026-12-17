package cz.hopik4kids.cms.familyapp.schools;

import cz.hopik4kids.cms.familyapp.domain.SchoolImport;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import cz.hopik4kids.cms.familyapp.repository.SchoolImportRepository;
import cz.hopik4kids.cms.familyapp.service.SchoolDirectoryService;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolImportDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Keeps {@code school} in sync with the MŠMT register (docs/family-app.md §11). Runs on startup when the
 * table is empty (in the background, boot isn't blocked), monthly by cron, and from the admin (download, or
 * a CSV exported by hand and uploaded per kind). Upsert by place id; places missing from a fresh import of
 * their kind become inactive, never deleted. All or nothing: a kind with fewer than
 * {@code app.family.schools.min-rows-per-kind} rows or an unexpected header aborts with no change.
 * One import at a time per instance.
 */
@Service
public class SchoolImportService {

    private static final Logger log = LoggerFactory.getLogger(SchoolImportService.class);

    private final SchoolRegisterClient client;
    private final SchoolImportRepository imports;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SchoolDirectoryService directory;
    private final int minRows;
    private final boolean importOnStartup;
    private final AtomicBoolean running = new AtomicBoolean();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "school-import");
        t.setDaemon(true);
        return t;
    });

    public SchoolImportService(SchoolRegisterClient client, SchoolImportRepository imports,
                               NamedParameterJdbcTemplate jdbc, PlatformTransactionManager txManager,
                               SchoolDirectoryService directory,
                               @Value("${app.family.schools.min-rows-per-kind:1000}") int minRows,
                               @Value("${app.family.schools.import-on-startup:true}") boolean importOnStartup) {
        this.client = client;
        this.imports = imports;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.directory = directory;
        this.minRows = minRows;
        this.importOnStartup = importOnStartup;
    }

    /** Counts of one applied import. */
    public record Result(Map<SchoolKind, Integer> rows, int inserted, int updated, int deactivated) {
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    /** Runs interrupted by a restart would stay "running" forever; on an empty table, fills it in the background. */
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        jdbc.update("""
                update school_import set status = 'FAILED', finished_at = now(), message = 'Přerušeno restartem serveru'
                 where status = 'RUNNING'
                """, new MapSqlParameterSource());
        Long count = jdbc.queryForObject("select count(*) from school", new MapSqlParameterSource(), Long.class);
        if (importOnStartup && count != null && count == 0) {
            log.info("School table is empty, importing the MŠMT register in the background");
            startRegisterImport(null);
        }
    }

    @Scheduled(cron = "${app.family.schools.import-cron:0 0 4 1 * *}", zone = "Europe/Prague")
    public void monthly() {
        try {
            startRegisterImport(null);
        } catch (ApiException e) {
            log.info("School import already running, monthly run skipped");
        }
    }

    /** Admin "Aktualizovat z rejstříku": starts the download in the background and returns the running import. */
    public SchoolImportDto startRegisterImport(String userId) {
        if (!running.compareAndSet(false, true)) {
            throw ApiException.conflict("IMPORT_RUNNING", "Import už běží, chvíli počkej");
        }
        try {
            SchoolImport run = begin(SchoolImport.SOURCE_REGISTER, List.of(SchoolKind.values()), userId);
            executor.submit(() -> {
                try {
                    runRegister(run.getId());
                } finally {
                    running.set(false);
                }
            });
            return SchoolImportDto.from(run);
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
    }

    /** Download both kinds, then apply them together. Synchronous; used by the background run. */
    void runRegister(String importId) {
        try {
            Map<SchoolKind, byte[]> files = new EnumMap<>(SchoolKind.class);
            for (SchoolKind kind : SchoolKind.values()) {
                files.put(kind, client.exportPlaces(kind));
            }
            finish(importId, apply(files));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(importId, "Import přerušen");
        } catch (Exception e) {
            log.warn("School register import failed: {}", e.getMessage());
            fail(importId, message(e));
        }
    }

    /** Admin fallback: a CSV exported by hand from isv.gov.cz/rssz for one kind. Synchronous. */
    public SchoolImportDto importUpload(SchoolKind kind, byte[] csv, String userId) {
        if (!running.compareAndSet(false, true)) {
            throw ApiException.conflict("IMPORT_RUNNING", "Import už běží, chvíli počkej");
        }
        try {
            SchoolImport run = begin(SchoolImport.SOURCE_UPLOAD, List.of(kind), userId);
            try {
                finish(run.getId(), apply(Map.of(kind, csv)));
            } catch (Exception e) {
                fail(run.getId(), message(e));
            }
            return SchoolImportDto.from(imports.findById(run.getId()).orElseThrow());
        } finally {
            running.set(false);
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    /**
     * Parses every file first and checks the guard, then upserts all kinds in one transaction. Throws
     * (changing nothing) on a bad header or too few rows.
     */
    public Result apply(Map<SchoolKind, byte[]> files) {
        Map<SchoolKind, List<SchoolRegisterCsv.Row>> parsed = new EnumMap<>(SchoolKind.class);
        for (var e : files.entrySet()) {
            List<SchoolRegisterCsv.Row> rows = SchoolRegisterCsv.parse(e.getValue(), e.getKey());
            if (rows.size() < minRows) {
                throw new SchoolRegisterCsv.FormatException("Rejstřík vrátil jen " + rows.size() + " míst ("
                        + label(e.getKey()) + "), čekáme aspoň " + minRows + ". Nic se nezměnilo.");
            }
            parsed.put(e.getKey(), rows);
        }
        Result result = tx.execute(status -> upsert(parsed));
        directory.invalidate();
        return result;
    }

    private Result upsert(Map<SchoolKind, List<SchoolRegisterCsv.Row>> parsed) {
        Timestamp now = Timestamp.from(Instant.now());
        int inserted = 0;
        int updated = 0;
        int deactivated = 0;
        Map<SchoolKind, Integer> counts = new EnumMap<>(SchoolKind.class);
        Set<String> existing = new HashSet<>(jdbc.queryForList("select id from school",
                new MapSqlParameterSource(), String.class));
        for (var e : parsed.entrySet()) {
            SchoolKind kind = e.getKey();
            List<SchoolRegisterCsv.Row> rows = e.getValue();
            Set<String> activeOfKind = new HashSet<>(jdbc.queryForList(
                    "select id from school where kind = :kind and active = true",
                    new MapSqlParameterSource("kind", kind.name()), String.class));
            Set<String> seen = new HashSet<>();
            List<SqlParameterSource> batch = new ArrayList<>(rows.size());
            for (SchoolRegisterCsv.Row r : rows) {
                seen.add(r.placeId());
                if (existing.contains(r.placeId())) {
                    updated++;
                } else {
                    inserted++;
                }
                batch.add(new MapSqlParameterSource()
                        .addValue("id", r.placeId()).addValue("now", now).addValue("kind", kind.name())
                        .addValue("izo", r.izo()).addValue("redIzo", r.redIzo()).addValue("name", r.name())
                        .addValue("street", r.street()).addValue("city", r.city()).addValue("district", r.district())
                        .addValue("cityKey", r.cityKey()).addValue("searchText", r.searchText()));
            }
            jdbc.batchUpdate("""
                    insert into school (id, created_at, updated_at, kind, izo, red_izo, name, street, city, district,
                                        city_key, search_text, active)
                    values (:id, :now, :now, :kind, :izo, :redIzo, :name, :street, :city, :district,
                            :cityKey, :searchText, true)
                    on conflict (id) do update set updated_at = excluded.updated_at, kind = excluded.kind,
                        izo = excluded.izo, red_izo = excluded.red_izo, name = excluded.name,
                        street = excluded.street, city = excluded.city, district = excluded.district,
                        city_key = excluded.city_key, search_text = excluded.search_text, active = true
                    """, batch.toArray(SqlParameterSource[]::new));
            List<SqlParameterSource> gone = activeOfKind.stream().filter(id -> !seen.contains(id))
                    .map(id -> (SqlParameterSource) new MapSqlParameterSource("id", id).addValue("now", now))
                    .toList();
            if (!gone.isEmpty()) {
                jdbc.batchUpdate("update school set active = false, updated_at = :now where id = :id",
                        gone.toArray(SqlParameterSource[]::new));
            }
            deactivated += gone.size();
            counts.put(kind, rows.size());
        }
        return new Result(counts, inserted, updated, deactivated);
    }

    private SchoolImport begin(String source, List<SchoolKind> kinds, String userId) {
        SchoolImport run = new SchoolImport();
        run.setSource(source);
        run.setStatus(SchoolImport.RUNNING);
        run.setKinds(kinds.stream().map(Enum::name).collect(Collectors.joining(",")));
        run.setTriggeredBy(userId);
        return imports.save(run);
    }

    private void finish(String importId, Result r) {
        SchoolImport run = imports.findById(importId).orElseThrow();
        run.setStatus(SchoolImport.SUCCEEDED);
        run.setFinishedAt(Instant.now());
        run.setKindergartens(r.rows().get(SchoolKind.KINDERGARTEN));
        run.setPrimarySchools(r.rows().get(SchoolKind.PRIMARY));
        run.setInserted(r.inserted());
        run.setUpdated(r.updated());
        run.setDeactivated(r.deactivated());
        imports.save(run);
        log.info("School import {} done: {} rows, {} new, {} updated, {} deactivated", importId, r.rows(),
                r.inserted(), r.updated(), r.deactivated());
    }

    private void fail(String importId, String message) {
        SchoolImport run = imports.findById(importId).orElseThrow();
        run.setStatus(SchoolImport.FAILED);
        run.setFinishedAt(Instant.now());
        run.setMessage(message);
        imports.save(run);
    }

    private static String message(Exception e) {
        if (e instanceof SchoolRegisterCsv.FormatException) {
            return e.getMessage();
        }
        String m = e.getMessage();
        return "Import selhal: " + (m == null ? e.getClass().getSimpleName() : m.length() > 300 ? m.substring(0, 300) : m);
    }

    private static String label(SchoolKind kind) {
        return kind == SchoolKind.KINDERGARTEN ? "mateřské školy" : "základní školy";
    }
}
