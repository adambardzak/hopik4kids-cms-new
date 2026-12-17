package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.ProfileOutfit;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.ProfileOutfitRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.Profile;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Looking up the household's profiles for a request and turning them into the app's {@code Profile}.
 * <p>v1 endpoints that gained {@code profileId} (points, challenges, rewards, crews) keep working for the app
 * already in the stores: when the parameter is missing, the household's oldest child profile is used (else its
 * oldest profile). A profile of another household is 404 {@code PROFILE_NOT_FOUND}, never a hint it exists.
 */
@Component
public class Profiles {

    private final AppProfileRepository profiles;
    private final ProfileOutfitRepository outfits;
    private final SchoolRepository schools;

    public Profiles(AppProfileRepository profiles, ProfileOutfitRepository outfits, SchoolRepository schools) {
        this.profiles = profiles;
        this.outfits = outfits;
        this.schools = schools;
    }

    /** The requested profile of my household, or the v1 fallback; empty when the household has no profile. */
    public Optional<AppProfile> find(FamilyPrincipal p, String profileId) {
        if (profileId != null && !profileId.isBlank()) {
            return Optional.of(own(p.familyId(), profileId.trim()));
        }
        List<AppProfile> all = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(p.familyId());
        return all.stream().filter(x -> x.getKind() != ProfileKind.ADULT).findFirst()
                .or(() -> all.stream().findFirst());
    }

    /** Like {@link #find}, but a household without any profile gets 400 {@code PROFILE_REQUIRED}. */
    public AppProfile require(FamilyPrincipal p, String profileId) {
        return find(p, profileId).orElseThrow(() -> ApiException.badRequest("PROFILE_REQUIRED",
                "Nejdřív prosím vytvořte profil, kdo bude sportovat"));
    }

    public AppProfile own(String familyId, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            throw notFound();
        }
        return profiles.findByIdAndFamilyId(profileId, familyId).orElseThrow(Profiles::notFound);
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "Profil nenalezen");
    }

    public Profile toDto(AppProfile p, String myParentId) {
        return toDtos(List.of(p), myParentId).get(0);
    }

    public List<Profile> toDtos(Collection<AppProfile> list, String myParentId) {
        Map<String, School> bySchool = new HashMap<>();
        schools.findAllById(list.stream().map(AppProfile::getSchoolId).filter(Objects::nonNull).distinct().toList())
                .forEach(s -> bySchool.put(s.getId(), s));
        Map<String, Map<String, String>> outfit = new HashMap<>();
        for (ProfileOutfit o : outfits.findByProfileIdIn(list.stream().map(AppProfile::getId).toList())) {
            outfit.computeIfAbsent(o.getProfileId(), k -> new LinkedHashMap<>()).put(o.getSlot().api(), o.getItemKey());
        }
        return list.stream().map(p -> {
            School s = p.getSchoolId() == null ? null : bySchool.get(p.getSchoolId());
            return new Profile(p.getId(), p.getKind().api(), p.getNickname(), p.getAvatar(),
                    p.getParentId() != null && p.getParentId().equals(myParentId),
                    p.getSchoolId(), s == null ? null : SchoolDto.from(s), p.getXp(), p.getLevel(),
                    XpService.nextLevelXp(p.getLevel()), outfit.getOrDefault(p.getId(), Map.of()));
        }).toList();
    }
}
