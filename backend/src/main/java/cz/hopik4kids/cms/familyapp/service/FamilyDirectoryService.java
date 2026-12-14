package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.repository.LocationRepository;
import cz.hopik4kids.cms.familyapp.repository.KindergartenClassRepository;
import cz.hopik4kids.cms.familyapp.web.dto.KindergartenClassDto;
import cz.hopik4kids.cms.familyapp.web.dto.KindergartenDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Kindergartens and classes the app offers when adding a child. */
@Service
public class FamilyDirectoryService {

    private final LocationRepository locations;
    private final KindergartenClassRepository classes;

    public FamilyDirectoryService(LocationRepository locations, KindergartenClassRepository classes) {
        this.locations = locations;
        this.classes = classes;
    }

    @Transactional(readOnly = true)
    public List<KindergartenDto> kindergartens() {
        return locations.findByInFamilyAppTrueOrderByCityAscNameAsc().stream().map(KindergartenDto::from).toList();
    }

    @Transactional(readOnly = true)
    public List<KindergartenClassDto> classes(String kindergartenId) {
        locations.findById(kindergartenId).filter(Location::isInFamilyApp)
                .orElseThrow(() -> ApiException.notFound("Školka nenalezena"));
        return classes.findByLocationIdAndActiveTrueOrderByNameAsc(kindergartenId).stream()
                .map(KindergartenClassDto::from).toList();
    }
}
