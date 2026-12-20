package cz.hopik4kids.cms.registrations.service;

import cz.hopik4kids.cms.core.repository.ProgramRepository;
import cz.hopik4kids.cms.kernel.email.EmailService;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.registrations.repository.RegistrationRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bulk email to parents of a program's active participants (prd §6A.3), or to every parent with an
 * active registration. Segmented — no manual address copying. Mails go out one by one in the
 * background (hundreds of SMTP round-trips would outlast the HTTP request); every attempt lands in
 * the email log.
 */
@Service
public class BulkEmailService {

    private static final Logger log = LoggerFactory.getLogger(BulkEmailService.class);

    private final RegistrationRepository registrations;
    private final ProgramRepository programs;
    private final EmailService email;
    private final AuditService audit;
    /** One worker: two bulk sends never interleave, SMTP is not hammered in parallel. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bulk-email");
        t.setDaemon(true);
        return t;
    });

    public BulkEmailService(RegistrationRepository registrations,
                            ProgramRepository programs,
                            EmailService email,
                            AuditService audit) {
        this.registrations = registrations;
        this.programs = programs;
        this.email = email;
        this.audit = audit;
    }

    /** Recipient emails (distinct parent emails of active registrations); no programs = everyone. */
    @Transactional(readOnly = true)
    public List<String> recipients(List<String> programIds) {
        List<String> ids = programIds == null ? List.of()
                : programIds.stream().filter(i -> i != null && !i.isBlank()).distinct().toList();
        List<String> raw;
        if (ids.isEmpty()) {
            raw = registrations.findAllParentEmails();
        } else {
            for (String id : ids) {
                programs.findById(id).orElseThrow(() -> ApiException.notFound("Program nenalezen"));
            }
            raw = registrations.findParentEmailsByPrograms(ids);
        }
        // The same address can sit on several parent rows, differing only in case/whitespace.
        var unique = new LinkedHashMap<String, String>();
        for (String e : raw) {
            String t = e == null ? "" : e.trim();
            if (!t.isEmpty()) unique.putIfAbsent(t.toLowerCase(), t);
        }
        return List.copyOf(unique.values());
    }

    /** {@code started}: the sending continues in the background; progress shows in the email log. */
    public record SendResult(int total, int sent, int failed, boolean started) {
    }

    /**
     * @param testTo when non-null the mail goes only there (a preview), prefixed "TEST – ".
     */
    public SendResult send(List<String> programIds, String subject, String body, String testTo) {
        if (subject == null || subject.isBlank() || body == null || body.isBlank()) {
            throw ApiException.badRequest("MISSING_CONTENT", "Předmět i text jsou povinné");
        }
        if (testTo != null && !testTo.isBlank()) {
            boolean ok = email.send(testTo.trim(), "TEST – " + subject, body);
            return new SendResult(1, ok ? 1 : 0, ok ? 0 : 1, false);
        }
        List<String> emails = recipients(programIds);
        boolean everyone = programIds == null || programIds.stream().allMatch(i -> i == null || i.isBlank());
        if (emails.isEmpty()) {
            throw ApiException.badRequest("NO_RECIPIENTS", "Žádní příjemci");
        }
        audit.record("bulk-email", everyone ? "All" : "Program",
                everyone ? "all" : String.join(",", programIds),
                "{\"total\":" + emails.size() + "}");
        worker.submit(() -> {
            int sent = 0, failed = 0;
            for (String to : emails) {
                if (email.send(to, subject, body)) sent++;
                else failed++;
            }
            log.info("Bulk email '{}' finished: {} sent, {} failed", subject, sent, failed);
        });
        return new SendResult(emails.size(), 0, 0, true);
    }
}
