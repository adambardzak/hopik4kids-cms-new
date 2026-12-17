package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.SchoolImport;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import cz.hopik4kids.cms.familyapp.repository.SchoolImportRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.schools.SchoolImportService;
import cz.hopik4kids.cms.familyapp.schools.SchoolText;
import cz.hopik4kids.cms.familyapp.web.dto.AdminSchoolDtos.SchoolRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminSchoolDtos.Summary;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolImportDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Admin "Školy" (docs/family-app.md §6): register import status and triggers, school search with child counts. */
@Service
public class AdminSchoolService {

    private final SchoolRepository schools;
    private final SchoolImportRepository imports;
    private final SchoolImportService importer;
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditService audit;

    public AdminSchoolService(SchoolRepository schools, SchoolImportRepository imports, SchoolImportService importer,
                              NamedParameterJdbcTemplate jdbc, AuditService audit) {
        this.schools = schools;
        this.imports = imports;
        this.importer = importer;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Summary summary() {
        Long withSchool = jdbc.queryForObject("select count(*) from app_profile where school_id is not null",
                new MapSqlParameterSource(), Long.class);
        return new Summary(schools.countByKindAndActiveTrue(SchoolKind.KINDERGARTEN),
                schools.countByKindAndActiveTrue(SchoolKind.PRIMARY), schools.countByActiveFalse(),
                withSchool == null ? 0 : withSchool,
                imports.findFirstByOrderByCreatedAtDesc().map(SchoolImportDto::from).orElse(null),
                imports.findFirstByStatusOrderByCreatedAtDesc(SchoolImport.SUCCEEDED).map(SchoolImportDto::from).orElse(null),
                importer.isRunning());
    }

    /**
     * Every word of {@code q} must appear in the name, street or city (case and diacritics ignored). Schools
     * with most children first, then by city and name. {@code page} is 1-based; {@code pageSize} 1..200 (50).
     */
    @Transactional(readOnly = true)
    public PageResponse<SchoolRow> search(String q, Integer page, Integer pageSize) {
        int size = pageSize == null ? 50 : Math.max(1, Math.min(200, pageSize));
        int pg = page == null ? 1 : Math.max(1, page);
        List<String> words = Arrays.stream(SchoolText.fold(q == null ? "" : q).trim().split("\\s+"))
                .filter(w -> !w.isEmpty()).limit(8).toList();
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("limit", size).addValue("offset", (pg - 1) * size);
        List<String> conditions = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            conditions.add("s.search_text like :w" + i + " escape '\\'");
            params.addValue("w" + i, "%" + likeEscape(words.get(i)) + "%");
        }
        String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        Long total = jdbc.queryForObject("select count(*) from school s" + where, params, Long.class);
        List<SchoolRow> items = jdbc.query("""
                select s.id, s.kind, s.name, s.street, s.city, s.district, s.active,
                       (select count(*) from app_profile c where c.school_id = s.id) as children
                  from school s""" + where + """

                 order by children desc, s.city, s.name, s.id
                 limit :limit offset :offset
                """, params, (rs, i) -> new SchoolRow(rs.getString("id"),
                rs.getString("kind").toLowerCase(Locale.ROOT), rs.getString("name"), rs.getString("street"),
                rs.getString("city"), rs.getString("district"), rs.getBoolean("active"), rs.getLong("children")));
        return new PageResponse<>(items, total == null ? 0 : total, pg, size);
    }

    /** "Aktualizovat z rejstříku": downloads both kinds in the background. */
    public SchoolImportDto startRegisterImport() {
        SchoolImportDto run = importer.startRegisterImport(SecurityUtils.currentUserId());
        audit.record("familyapp.schools.import", "SchoolImport", run.id(), "{\"source\":\"register\"}");
        return run;
    }

    /** CSV exported by hand from isv.gov.cz/rssz for one kind; 400 with the reason when it is rejected. */
    public SchoolImportDto importUpload(String kind, byte[] csv) {
        SchoolKind k = switch (kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT)) {
            case "kindergarten" -> SchoolKind.KINDERGARTEN;
            case "primary" -> SchoolKind.PRIMARY;
            default -> throw ApiException.badRequest("INVALID_KIND", "Vyber druh školy: mateřská nebo základní");
        };
        if (csv == null || csv.length == 0) {
            throw ApiException.badRequest("MISSING_FILE", "Vyber CSV soubor");
        }
        SchoolImportDto run = importer.importUpload(k, csv, SecurityUtils.currentUserId());
        audit.record("familyapp.schools.import", "SchoolImport", run.id(),
                "{\"source\":\"upload\",\"kind\":\"" + k.api() + "\",\"status\":\"" + run.status() + "\"}");
        if (!"succeeded".equals(run.status())) {
            throw ApiException.badRequest("IMPORT_FAILED", run.message());
        }
        return run;
    }

    private static String likeEscape(String q) {
        return q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
