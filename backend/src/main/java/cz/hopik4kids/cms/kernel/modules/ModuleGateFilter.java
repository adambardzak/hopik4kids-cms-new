package cz.hopik4kids.cms.kernel.modules;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Answers 404 for the API of a package that is not part of this deployment's plan. */
@Component
public class ModuleGateFilter extends OncePerRequestFilter {

    private final ProductModules modules;

    public ModuleGateFilter(ProductModules modules) {
        this.modules = modules;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        ProductModules.Module blocked = modules.blockedBy(request.getRequestURI());
        if (blocked == null) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpStatus.NOT_FOUND.value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":{\"code\":\"MODULE_DISABLED\",\"message\":\"Modul „"
                + blocked.label() + "“ není součástí vašeho balíčku\"}}");
    }
}
