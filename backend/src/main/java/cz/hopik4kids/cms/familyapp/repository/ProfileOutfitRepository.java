package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.ProfileOutfit;
import cz.hopik4kids.cms.familyapp.domain.WardrobeSlot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProfileOutfitRepository extends JpaRepository<ProfileOutfit, String> {

    List<ProfileOutfit> findByProfileIdIn(Collection<String> profileIds);

    Optional<ProfileOutfit> findByProfileIdAndSlot(String profileId, WardrobeSlot slot);
}
