package cz.hopik4kids.cms.familyapp.web.dto;

/** Admin "Školy" (docs/family-app.md §6). */
public final class AdminSchoolDtos {

    private AdminSchoolDtos() {
    }

    /**
     * Active schools per kind, places gone from the register, children with a school; the latest import
     * (any outcome) and the latest successful one; {@code running} while a register download is in progress.
     */
    public record Summary(long kindergartens, long primarySchools, long inactive, long childrenWithSchool,
                          SchoolImportDto lastImport, SchoolImportDto lastSuccess, boolean running) {
    }

    /** {@code kind} kindergarten|primary; {@code childCount} children in the app with this school. */
    public record SchoolRow(String id, String kind, String name, String street, String city, String district,
                            boolean active, long childCount) {
    }
}
