package cz.hopik4kids.cms.registrations.service;

import cz.hopik4kids.cms.core.domain.Program;
import cz.hopik4kids.cms.core.repository.ProgramRepository;
import cz.hopik4kids.cms.billing.domain.Invoice;
import cz.hopik4kids.cms.billing.domain.InvoiceStatus;
import cz.hopik4kids.cms.billing.repository.InvoiceRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.registrations.domain.PaymentStatus;
import cz.hopik4kids.cms.registrations.domain.Registration;
import cz.hopik4kids.cms.registrations.domain.RegistrationStatus;
import cz.hopik4kids.cms.registrations.repository.RegistrationRepository;
import cz.hopik4kids.cms.registrations.web.dto.AdminRegistrationDto;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminRegistrationService {

    private final RegistrationRepository registrations;
    private final ProgramRepository programs;
    private final InvoiceRepository invoices;
    private final AuditService audit;
    private final cz.hopik4kids.cms.billing.service.InsuranceConfirmationService insuranceConfirmation;
    // Lazy: billing depends on registrations too.
    private final org.springframework.beans.factory.ObjectProvider<cz.hopik4kids.cms.billing.service.InvoiceService> invoiceService;
    private final org.springframework.beans.factory.ObjectProvider<cz.hopik4kids.cms.billing.service.InvoiceEmailService> invoiceEmailService;

    public AdminRegistrationService(RegistrationRepository registrations,
                                    ProgramRepository programs,
                                    InvoiceRepository invoices,
                                    AuditService audit,
                                    cz.hopik4kids.cms.billing.service.InsuranceConfirmationService insuranceConfirmation,
                                    org.springframework.beans.factory.ObjectProvider<cz.hopik4kids.cms.billing.service.InvoiceService> invoiceService,
                                    org.springframework.beans.factory.ObjectProvider<cz.hopik4kids.cms.billing.service.InvoiceEmailService> invoiceEmailService) {
        this.invoiceService = invoiceService;
        this.invoiceEmailService = invoiceEmailService;
        this.registrations = registrations;
        this.programs = programs;
        this.invoices = invoices;
        this.audit = audit;
        this.insuranceConfirmation = insuranceConfirmation;
    }

    @Transactional(readOnly = true)
    public List<AdminRegistrationDto> list(String programId, String paymentStatus, String q, String scope) {
        PaymentStatus ps = EnumParser.parse(PaymentStatus.class, paymentStatus, "paymentStatus");
        List<Registration> rows = registrations.findForAdmin(blankToNull(programId), ps, blankToNull(q), normalizeScope(scope), java.time.LocalDate.now());
        // Batch-load invoices to derive overdue + invoiceId without N+1.
        Map<String, Invoice> byReg = invoices
                .findByRegistrationIdIn(rows.stream().map(Registration::getId).toList())
                .stream()
                .collect(Collectors.toMap(Invoice::getRegistrationId, Function.identity(), (a, b) -> a));
        return rows.stream()
                .map(r -> toDto(r, byReg.get(r.getId())))
                .toList();
    }

    private static String normalizeScope(String scope) {
        return "past".equals(scope) || "all".equals(scope) ? scope : "current";
    }

    @Transactional(readOnly = true)
    public AdminRegistrationDto get(String id) {
        Registration r = find(id);
        return toDto(r, invoices.findByRegistrationId(id).orElse(null));
    }

    public record ConfirmResult(int total, int sent, int failed) {
    }

    /**
     * The interest-only program is going ahead: switch it to a normal program and send every
     * registered parent the invoice + full info (same mail as a regular registration).
     * Safe to repeat: registrations that already have an invoice are skipped, so a second call
     * retries only the ones that failed. Deliberately not one big transaction - one bad address
     * must not roll back the others.
     */
    public ConfirmResult confirmOpening(String programId) {
        Program program = programs.findById(programId)
                .orElseThrow(() -> ApiException.notFound("Program nenalezen"));
        if (program.isInterestOnly()) {
            program.setInterestOnly(false);
            programs.save(program);
        }
        int sent = 0, failed = 0;
        for (Registration r : registrations.findForAdmin(programId, null, null, "all", java.time.LocalDate.now())) {
            if (r.getStatus() != RegistrationStatus.ACTIVE || r.getPriceSnapshot() <= 0
                    || invoices.findByRegistrationId(r.getId()).isPresent()) {
                continue;
            }
            String to = r.getChild().getParent().getEmail();
            if (to == null || to.isBlank()) {
                failed++;
                continue;
            }
            try {
                var invoice = invoiceService.getObject().createFromRegistration(r.getId());
                invoiceEmailService.getObject().sendWelcome(invoice.id(), r.getChild().getFullName(), program);
                sent++;
            } catch (Exception e) {
                failed++;
            }
        }
        audit.record("confirm-opening", "Program", programId, "{\"sent\":" + sent + ",\"failed\":" + failed + "}");
        return new ConfirmResult(sent + failed, sent, failed);
    }

    /** Build the DTO with invoice-derived overdue flag + invoice id. */
    private AdminRegistrationDto toDto(Registration r, Invoice inv) {
        boolean overdue = inv != null
                && inv.getStatus() == InvoiceStatus.UNPAID
                && r.getPaymentStatus() != PaymentStatus.PAID
                && r.getPaymentStatus() != PaymentStatus.CANCELLED
                && inv.getDueDate() != null
                && inv.getDueDate().isBefore(LocalDate.now());
        return AdminRegistrationDto.from(r, overdue, inv == null ? null : inv.getId());
    }

    /** Soft-delete (prd §4.9): status=cancelled, decrement spotsTaken transactionally. */
    @Transactional
    public AdminRegistrationDto cancel(String id) {
        Registration r = find(id);
        if (r.getStatus() == RegistrationStatus.CANCELLED) {
            return AdminRegistrationDto.from(r);
        }
        r.setStatus(RegistrationStatus.CANCELLED);
        r.setPaymentStatus(PaymentStatus.CANCELLED);
        registrations.save(r);

        Program program = programs.findByIdForUpdate(r.getProgram().getId()).orElseThrow();
        program.setSpotsTaken(Math.max(0, program.getSpotsTaken() - 1));
        programs.save(program);

        audit.record("cancel", "Registration", id);
        return AdminRegistrationDto.from(r);
    }

    /**
     * Moves an active registration to another program/term (e.g. Tuesday -> Thursday).
     * Capacity is checked and both {@code spotsTaken} counters are updated in the same transaction.
     * The price snapshot and the invoice stay as they were (already issued/paid); past attendance
     * stays with the original program.
     */
    @Transactional
    public AdminRegistrationDto moveToProgram(String id, String targetProgramId) {
        Registration r = find(id);
        if (r.getStatus() == RegistrationStatus.CANCELLED) {
            throw ApiException.badRequest("REGISTRATION_CANCELLED", "Zrušenou registraci nelze přesunout");
        }
        String fromId = r.getProgram().getId();
        if (fromId.equals(targetProgramId)) {
            throw ApiException.badRequest("SAME_PROGRAM", "Dítě už v tomto termínu je");
        }
        // Lock in a stable order so two concurrent moves can't deadlock.
        boolean fromFirst = fromId.compareTo(targetProgramId) < 0;
        Program first = programs.findByIdForUpdate(fromFirst ? fromId : targetProgramId)
                .orElseThrow(() -> ApiException.badRequest("INVALID_PROGRAM", "Program nenalezen"));
        Program second = programs.findByIdForUpdate(fromFirst ? targetProgramId : fromId)
                .orElseThrow(() -> ApiException.badRequest("INVALID_PROGRAM", "Program nenalezen"));
        Program from = fromFirst ? first : second;
        Program target = fromFirst ? second : first;

        if (target.getStatus() == cz.hopik4kids.cms.core.domain.ProgramStatus.ARCHIVED) {
            throw ApiException.badRequest("PROGRAM_INACTIVE", "Do archivovaného programu přesunout nelze");
        }
        if (target.getCapacity() != null && target.getSpotsTaken() >= target.getCapacity()) {
            throw ApiException.badRequest("PROGRAM_FULL", "Vybraný termín je plně obsazený");
        }

        from.setSpotsTaken(Math.max(0, from.getSpotsTaken() - 1));
        target.setSpotsTaken(target.getSpotsTaken() + 1);
        programs.save(from);
        programs.save(target);
        r.setProgram(target);
        registrations.save(r);

        audit.record("move", "Registration", id, from.getName() + " -> " + target.getName());
        return toDto(r, invoices.findByRegistrationId(id).orElse(null));
    }

    @Transactional
    public AdminRegistrationDto setPaymentStatus(String id, String status) {
        Registration r = find(id);
        PaymentStatus ps = EnumParser.parseRequired(PaymentStatus.class, status, "paymentStatus");
        r.setPaymentStatus(ps);
        registrations.save(r);

        // Keep the linked invoice in sync (two-way): marking a registration paid marks its invoice
        // paid, and reverting to unpaid reopens it. Cancelled invoices are left untouched.
        invoices.findByRegistrationId(id).ifPresent(inv -> {
            if (inv.getStatus() == InvoiceStatus.CANCELLED) {
                return;
            }
            if (ps == PaymentStatus.PAID && inv.getStatus() != InvoiceStatus.PAID) {
                inv.setStatus(InvoiceStatus.PAID);
                inv.setPaidAt(java.time.Instant.now());
                invoices.save(inv);
            } else if ((ps == PaymentStatus.UNPAID || ps == PaymentStatus.INVOICE_SENT)
                    && inv.getStatus() == InvoiceStatus.PAID) {
                inv.setStatus(InvoiceStatus.UNPAID);
                inv.setPaidAt(null);
                invoices.save(inv);
            }
        });

        audit.record("payment-status", "Registration", id, "{\"status\":\"" + ps.name() + "\"}");
        // If this marks the registration paid, send the insurance confirmation if requested.
        if (ps == PaymentStatus.PAID) {
            insuranceConfirmation.sendIfRequested(id);
        }
        return AdminRegistrationDto.from(r);
    }

    /**
     * Correct the parent/payer name (e.g. the child's name was typed into the parent field).
     * Also rewrites the payer name on this registration's open invoice so the PDF is right.
     */
    @Transactional
    public AdminRegistrationDto updateParentName(String id, String name) {
        if (name == null || name.isBlank()) {
            throw ApiException.badRequest("NAME_REQUIRED", "Jméno rodiče je povinné");
        }
        String clean = name.trim();
        Registration r = find(id);
        r.getChild().getParent().setName(clean);
        registrations.save(r);
        invoices.findByRegistrationId(id).ifPresent(inv -> {
            if (inv.getStatus() != InvoiceStatus.CANCELLED) {
                inv.setPayerName(clean);
                invoices.save(inv);
            }
        });
        audit.record("parent-name", "Registration", id);
        return AdminRegistrationDto.from(r);
    }

    private Registration find(String id) {
        return registrations.findById(id)
                .orElseThrow(() -> ApiException.notFound("Registrace nenalezena"));
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
