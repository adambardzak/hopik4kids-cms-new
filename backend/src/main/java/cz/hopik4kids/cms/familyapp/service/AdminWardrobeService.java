package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.WardrobeItem;
import cz.hopik4kids.cms.familyapp.domain.WardrobeSlot;
import cz.hopik4kids.cms.familyapp.repository.WardrobeItemRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Admin "Šatník" (docs/app-v2.md §5, §6). The key is what the app draws, so it is fixed once created; an item
 * is never deleted (a profile may wear it), only deactivated. Unknown keys are ignored by the app.
 */
@Service
public class AdminWardrobeService {

    static final Pattern KEY = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    static final int MAX_LEVEL = 100;

    private final WardrobeItemRepository items;
    private final AuditService audit;

    public AdminWardrobeService(WardrobeItemRepository items, AuditService audit) {
        this.items = items;
        this.audit = audit;
    }

    public record Item(String id, String key, String slot, String name, int unlockLevel, boolean active) {
    }

    /** {@code key} only on create. */
    public record ItemRequest(String key, String slot, String name, Integer unlockLevel, Boolean active) {
    }

    @Transactional(readOnly = true)
    public List<Item> list() {
        return items.findAllByOrderByUnlockLevelAscKeyAsc().stream().map(AdminWardrobeService::toDto).toList();
    }

    @Transactional
    public Item create(ItemRequest req) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        String key = req.key() == null ? "" : req.key().trim();
        if (key.length() > 40 || !KEY.matcher(key).matches()) {
            throw ApiException.badRequest("INVALID_KEY", "Klíč: malá písmena, číslice a pomlčky (max 40), např. cap-blue");
        }
        if (items.existsByKey(key)) {
            throw ApiException.conflict("KEY_EXISTS", "Položka s tímhle klíčem už existuje");
        }
        WardrobeItem i = new WardrobeItem();
        i.setKey(key);
        apply(i, req);
        i = items.save(i);
        audit.record("familyapp.wardrobe.create", "WardrobeItem", i.getId());
        return toDto(i);
    }

    @Transactional
    public Item update(String id, ItemRequest req) {
        WardrobeItem i = items.findById(id).orElseThrow(() -> ApiException.notFound("Položka nenalezena"));
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        apply(i, req);
        i = items.save(i);
        audit.record("familyapp.wardrobe.update", "WardrobeItem", i.getId());
        return toDto(i);
    }

    private static void apply(WardrobeItem i, ItemRequest req) {
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty() || name.length() > 60) {
            throw ApiException.badRequest("MISSING_NAME", "Název je povinný (max 60 znaků)");
        }
        if (req.unlockLevel() == null || req.unlockLevel() < 1 || req.unlockLevel() > MAX_LEVEL) {
            throw ApiException.badRequest("INVALID_LEVEL", "Úroveň odemčení musí být 1 až " + MAX_LEVEL);
        }
        i.setSlot(EnumParser.parseRequired(WardrobeSlot.class, req.slot(), "slot"));
        i.setName(name);
        i.setUnlockLevel(req.unlockLevel());
        if (req.active() != null) {
            i.setActive(req.active());
        }
    }

    private static Item toDto(WardrobeItem i) {
        return new Item(i.getId(), i.getKey(), i.getSlot().api(), i.getName(), i.getUnlockLevel(), i.isActive());
    }
}
