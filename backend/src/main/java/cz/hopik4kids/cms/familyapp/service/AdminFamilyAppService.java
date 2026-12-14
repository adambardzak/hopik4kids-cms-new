package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.repository.LocationRepository;
import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.KindergartenClassRepository;
import cz.hopik4kids.cms.familyapp.web.dto.AdminClassDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminClassRequest;
import cz.hopik4kids.cms.familyapp.web.dto.AdminKindergartenDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminKindergartenRequest;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/** Admin "Školky a třídy" (docs/family-app.md §6): which kindergartens the app offers, and their classes. */
@Service
public class AdminFamilyAppService {

    private static final int CLASS_NAME_MAX = 100;

    private final LocationRepository locations;
    private final KindergartenClassRepository classes;
    private final AppChildRepository children;
    private final AuditService audit;

    public AdminFamilyAppService(LocationRepository locations, KindergartenClassRepository classes,
                                 AppChildRepository children, AuditService audit) {
        this.locations = locations;
        this.classes = classes;
        this.children = children;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<AdminKindergartenDto> kindergartens() {
        return locations.findAll().stream()
                .sorted(Comparator.comparing(Location::getName, String.CASE_INSENSITIVE_ORDER))
                .map(l -> AdminKindergartenDto.from(l, classes.findByLocationIdOrderByNameAsc(l.getId()).size()))
                .toList();
    }

    @Transactional
    public AdminKindergartenDto updateKindergarten(String locationId, AdminKindergartenRequest req) {
        Location l = location(locationId);
        if (req.city() != null) {
            String city = req.city().trim();
            l.setCity(city.isEmpty() ? null : city);
        }
        if (req.inFamilyApp() != null) {
            l.setInFamilyApp(req.inFamilyApp());
        }
        if (l.isInFamilyApp() && (l.getCity() == null || l.getCity().isBlank())) {
            throw ApiException.badRequest("MISSING_CITY", "Pro zobrazení v aplikaci vyplň město");
        }
        l = locations.save(l);
        audit.record("familyapp.kindergarten.update", "Location", l.getId(),
                "{\"inFamilyApp\":" + l.isInFamilyApp() + "}");
        return AdminKindergartenDto.from(l, classes.findByLocationIdOrderByNameAsc(l.getId()).size());
    }

    @Transactional(readOnly = true)
    public List<AdminClassDto> classes(String locationId) {
        location(locationId);
        return classes.findByLocationIdOrderByNameAsc(locationId).stream().map(this::toDto).toList();
    }

    @Transactional
    public AdminClassDto createClass(String locationId, AdminClassRequest req) {
        location(locationId);
        String name = name(req.name());
        if (classes.existsByLocationIdAndNameIgnoreCase(locationId, name)) {
            throw ApiException.conflict("DUPLICATE_CLASS", "Třída s tímto názvem už ve školce je");
        }
        KindergartenClass c = new KindergartenClass();
        c.setLocationId(locationId);
        c.setName(name);
        c.setActive(req.active() == null || req.active());
        c = classes.save(c);
        audit.record("familyapp.class.create", "KindergartenClass", c.getId());
        return toDto(c);
    }

    @Transactional
    public AdminClassDto updateClass(String classId, AdminClassRequest req) {
        KindergartenClass c = kgClass(classId);
        if (req.name() != null) {
            String name = name(req.name());
            if (classes.existsByLocationIdAndNameIgnoreCaseAndIdNot(c.getLocationId(), name, c.getId())) {
                throw ApiException.conflict("DUPLICATE_CLASS", "Třída s tímto názvem už ve školce je");
            }
            c.setName(name);
        }
        if (req.active() != null) {
            c.setActive(req.active());
        }
        c = classes.save(c);
        audit.record("familyapp.class.update", "KindergartenClass", c.getId());
        return toDto(c);
    }

    /** Only an unused class can be deleted; a class with children is deactivated instead. */
    @Transactional
    public void deleteClass(String classId) {
        KindergartenClass c = kgClass(classId);
        if (children.countByClassId(classId) > 0) {
            throw ApiException.conflict("CLASS_IN_USE", "Třídu mají vybrané děti, můžeš ji jen skrýt");
        }
        classes.delete(c);
        audit.record("familyapp.class.delete", "KindergartenClass", classId);
    }

    private AdminClassDto toDto(KindergartenClass c) {
        return AdminClassDto.from(c, children.countByClassId(c.getId()));
    }

    private Location location(String id) {
        return locations.findById(id).orElseThrow(() -> ApiException.notFound("Školka nenalezena"));
    }

    private KindergartenClass kgClass(String id) {
        return classes.findById(id).orElseThrow(() -> ApiException.notFound("Třída nenalezena"));
    }

    private static String name(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty() || name.length() > CLASS_NAME_MAX) {
            throw ApiException.badRequest("MISSING_NAME", "Název třídy je povinný (max " + CLASS_NAME_MAX + " znaků)");
        }
        return name;
    }
}
