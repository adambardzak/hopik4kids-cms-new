package cz.hopik4kids.cms.kernel.modules;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Which packages are on for this deployment; the admin menu hides the rest. */
@RestController
@RequestMapping("/admin/api/modules")
public class ModulesController {

    public record ModuleDto(String key, String label, String description, boolean enabled) {
    }

    private final ProductModules modules;

    public ModulesController(ProductModules modules) {
        this.modules = modules;
    }

    @GetMapping
    public List<ModuleDto> list() {
        return ProductModules.ALL.values().stream()
                .map(m -> new ModuleDto(m.key(), m.label(), m.description(), modules.isEnabled(m.key())))
                .toList();
    }
}
