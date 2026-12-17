package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.SchoolImport;

import java.time.Instant;
import java.util.Locale;

/** Admin "Školy": one import run. {@code source} register|upload, {@code status} running|succeeded|failed. */
public record SchoolImportDto(String id, String source, String status, String kinds, Instant startedAt,
                              Instant finishedAt, Integer kindergartens, Integer primarySchools, Integer inserted,
                              Integer updated, Integer deactivated, String message) {

    public static SchoolImportDto from(SchoolImport i) {
        return new SchoolImportDto(i.getId(), i.getSource().toLowerCase(Locale.ROOT),
                i.getStatus().toLowerCase(Locale.ROOT), i.getKinds().toLowerCase(Locale.ROOT), i.getCreatedAt(),
                i.getFinishedAt(), i.getKindergartens(), i.getPrimarySchools(), i.getInserted(), i.getUpdated(),
                i.getDeactivated(), i.getMessage());
    }
}
