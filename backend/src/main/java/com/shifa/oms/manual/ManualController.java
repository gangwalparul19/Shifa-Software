package com.shifa.oms.manual;

import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.CurrentUserService;
import com.shifa.oms.auth.Role;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import java.nio.charset.StandardCharsets;

/**
 * Serves the user manual of the signed-in user's role.
 *
 * <ul>
 *   <li>{@code GET /api/manuals/me}: the caller's own manual (HTML, shown on screen).</li>
 *   <li>{@code GET /api/manuals/{roleKey}}: a manual by role key. An ADMIN may read any role's manual
 *       (to preview what each role is told); everyone else may only read their own, and gets 403 for another
 *       role's. An unknown key is 404.</li>
 *   <li>{@code GET /api/manuals/me/pdf} and {@code GET /api/manuals/{roleKey}/pdf}: where to download the PDF
 *       copy (with screenshots). The same rule applies. The PDF itself is NOT served from here: it lives in a
 *       private S3 bucket and the answer is a short-lived signed link to it (see {@link ManualPdfService}).</li>
 * </ul>
 *
 * <p>The manuals are not public static files on purpose: the single combined manual used to be served
 * without sign-in and described every role's abilities, admin included. See {@link ManualService}.
 */
@RestController
@RequestMapping("/api/manuals")
public class ManualController {

    private static final String STAFF_ROLES =
            "hasAnyRole('ADMIN','ACCOUNTANT','CA','SALESPERSON','TEAM_LEAD','CRM_LEAD',"
                    + "'PACKING_USER','PAYMENT_VERIFIER','POS_RECEPTIONIST')";

    private final ManualService manuals;
    private final ManualPdfService pdfs;
    private final CurrentUserService currentUserService;

    public ManualController(ManualService manuals, ManualPdfService pdfs, CurrentUserService currentUserService) {
        this.manuals = manuals;
        this.pdfs = pdfs;
        this.currentUserService = currentUserService;
    }

    /** The manual for the caller's own role. */
    @GetMapping(value = "/me", produces = MediaType.TEXT_HTML_VALUE)
    @PreAuthorize(STAFF_ROLES)
    public ResponseEntity<String> mine(WebRequest request) {
        AuthPrincipal actor = currentUserService.requireCurrentUser();
        return page(ManualService.keyOf(actor.role()), request);
    }

    /** A manual by role key: any role for an ADMIN, only the caller's own for everyone else. */
    @GetMapping(value = "/{roleKey}", produces = MediaType.TEXT_HTML_VALUE)
    @PreAuthorize(STAFF_ROLES)
    public ResponseEntity<String> forRole(@PathVariable String roleKey, WebRequest request) {
        requireMayRead(roleKey);
        return page(roleKey, request);
    }

    /** Where to download the PDF copy of the caller's own manual. */
    @GetMapping(value = "/me/pdf", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize(STAFF_ROLES)
    public ResponseEntity<ManualPdfService.PdfLink> minePdf() {
        AuthPrincipal actor = currentUserService.requireCurrentUser();
        return pdf(ManualService.keyOf(actor.role()));
    }

    /** Where to download the PDF copy of a role's manual: any role for an ADMIN, only the own role for others. */
    @GetMapping(value = "/{roleKey}/pdf", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize(STAFF_ROLES)
    public ResponseEntity<ManualPdfService.PdfLink> forRolePdf(@PathVariable String roleKey) {
        requireMayRead(roleKey);
        return pdf(roleKey);
    }

    /** 403 when a non-admin asks for another role's manual; 404 when the key names no manual at all. */
    private void requireMayRead(String roleKey) {
        AuthPrincipal actor = currentUserService.requireCurrentUser();
        boolean own = ManualService.keyOf(actor.role()).equals(roleKey);
        if (!own && actor.role() != Role.ADMIN) {
            throw new AccessDeniedException("You can only read the manual for your own role.");
        }
        manuals.requireKnown(roleKey);
    }

    private ResponseEntity<ManualPdfService.PdfLink> pdf(String roleKey) {
        manuals.requireKnown(roleKey);
        // The answer carries a signed link, so it must never be stored or shared.
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.VARY, HttpHeaders.AUTHORIZATION)
                .body(pdfs.link(roleKey));
    }

    private ResponseEntity<String> page(String roleKey, WebRequest request) {
        String etag = manuals.etag(roleKey);
        // Revalidate with the content hash: an unchanged manual costs a bodiless 304.
        if (request.checkNotModified(etag)) {
            return null;
        }
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .eTag(etag)
                // Private to the browser and checked again on every open. Vary matters: the address is the same for
                // every role ("/me"), so without it a browser shared by two people could show one person's manual to
                // the next one until the stored copy expired.
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.VARY, HttpHeaders.AUTHORIZATION)
                .header("X-Content-Type-Options", "nosniff")
                .body(manuals.html(roleKey));
    }
}
