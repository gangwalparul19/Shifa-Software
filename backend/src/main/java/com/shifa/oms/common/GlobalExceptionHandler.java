package com.shifa.oms.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.persistence.OptimisticLockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Global exception handler that renders every failure as the standard
 * {@link ErrorResponse} JSON envelope.
 *
 * <p>This is the skeleton wiring for task 1; individual modules add their own
 * {@link ApiException} subtypes, which are handled uniformly here.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public GlobalExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Any domain/application exception carrying its own status and code. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException ex, HttpServletRequest request) {
        List<String> details = (ex instanceof ValidationException ve && !ve.getDetails().isEmpty())
                ? ve.getDetails()
                : null;
        ErrorResponse body = ErrorResponse.of(
                ex.getStatus().value(),
                ex.getStatus().getReasonPhrase(),
                ex.getCode(),
                ex.getMessage(),
                request.getRequestURI(),
                details);
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    /** Bean-validation (@Valid) failures on request bodies. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                      HttpServletRequest request) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .toList();
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "VALIDATION_ERROR",
                "One or more fields are invalid.",
                request.getRequestURI(),
                details);
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * A request parameter (or path variable) could not be converted to the
     * handler's expected type — e.g. an unknown {@code status} enum value or a
     * non-numeric id. This is a client error, so render a 400 rather than letting
     * it fall through to the 500 fallback.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                            HttpServletRequest request) {
        String param = ex.getName();
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "INVALID_PARAMETER",
                "Invalid value for parameter '" + param + "'.",
                request.getRequestURI());
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * An uploaded file (e.g. a payment screenshot) exceeded the configured
     * multipart size limit. Render a clear 413 instead of the generic 500 so the
     * user knows to attach a smaller image.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex,
                                                             HttpServletRequest request) {
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.PAYLOAD_TOO_LARGE.value(),
                HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase(),
                "UPLOAD_TOO_LARGE",
                "The uploaded file is too large. Please attach a smaller screenshot.",
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(body);
    }

    /**
     * A concurrent update is a recoverable conflict, not a server failure. This
     * is especially common when an admin, packer, and courier update the same
     * order close together; the client should refresh the order and ask again.
     */
    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ErrorResponse> handleOptimisticLock(Exception ex, HttpServletRequest request) {
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                "CONCURRENT_UPDATE",
                "This record changed elsewhere. Refresh it and try again.",
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /**
     * The payment UTR unique index is a concurrency boundary. The friendly
     * repository pre-check normally catches reuse, but two requests can pass
     * that check concurrently and let the database reject one of them. Expose
     * only the stable domain message; never leak SQL, account ids, or UTRs.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex,
                                                                        HttpServletRequest request) {
        if (isPaymentUtrUniqueViolation(ex)) {
            ErrorResponse body = ErrorResponse.of(
                    HttpStatus.CONFLICT.value(),
                    HttpStatus.CONFLICT.getReasonPhrase(),
                    "PAYMENT_UTR_DUPLICATE",
                    "This UTR/reference is already recorded for the selected receiving account. Refresh and try again.",
                    request.getRequestURI());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
        }
        // Any other constraint failure (a duplicate key, a foreign-key reference) is a conflict
        // with existing data, not a server fault: report 409 and keep the detail in the log only.
        log.warn("Data integrity conflict for {} {}: {}", request.getMethod(), request.getRequestURI(),
                rootMessage(ex));
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                "DATA_CONFLICT",
                "This change conflicts with existing data. Refresh and try again.",
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private static String rootMessage(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage();
    }

    private boolean isPaymentUtrUniqueViolation(Throwable ex) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            String message = current.getMessage();
            if (message != null
                    && message.toLowerCase(Locale.ROOT).contains("uq_payments_receiving_account_utr")) {
                return true;
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return false;
    }

    /**
     * Authenticated user lacks the required authority. Written straight to the
     * response as JSON (bypassing content negotiation) so a 403 on a NON-JSON
     * request — e.g. the {@code text/event-stream} admin SSE feed or a binary
     * PDF/image endpoint — renders cleanly instead of failing with
     * "No acceptable representation".
     */
    @ExceptionHandler(AccessDeniedException.class)
    public void handleAccessDenied(AccessDeniedException ex, HttpServletRequest request,
                                   HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.FORBIDDEN, "FORBIDDEN",
                "You are not authorized to perform this action.");
    }

    /** Unauthenticated access to a protected endpoint (JSON, negotiation-free). */
    @ExceptionHandler(AuthenticationException.class)
    public void handleAuthentication(AuthenticationException ex, HttpServletRequest request,
                                     HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Authentication is required to access this resource.");
    }

    /**
     * Serialises an {@link ErrorResponse} directly to the servlet response as
     * JSON with the given status. Bypasses Spring's {@code Accept}-header content
     * negotiation, which would otherwise throw {@code HttpMediaTypeNotAcceptableException}
     * when the failing request only accepts a non-JSON type (SSE, PDF, image).
     */
    private void writeJsonError(HttpServletResponse response, HttpServletRequest request,
                                HttpStatus status, String code, String message) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ErrorResponse body = ErrorResponse.of(
                status.value(), status.getReasonPhrase(), code, message, request.getRequestURI());
        objectMapper.writeValue(response.getWriter(), body);
    }

    /**
     * Client disconnected mid-response (e.g. a browser tab closed the admin SSE
     * stream at {@code /api/admin/events}). Spring's async machinery surfaces the
     * broken-pipe write as an {@link IOException} / {@link AsyncRequestNotUsableException}
     * on the async dispatch, but the response is already committed and there is
     * nothing to send back. Log at DEBUG and write nothing (returning {@code null}
     * from a {@code ResponseEntity} handler marks the request handled with no body),
     * so a normal client disconnect never spams the log with ERROR stack traces or
     * a "no converter for text/event-stream" failure.
     */
    @ExceptionHandler({AsyncRequestNotUsableException.class, IOException.class})
    public ResponseEntity<ErrorResponse> handleClientDisconnect(Exception ex, HttpServletRequest request) {
        if (ex instanceof AsyncRequestNotUsableException || isClientDisconnect(ex)) {
            log.debug("Client disconnected during {} {}: {}",
                    request.getMethod(), request.getRequestURI(), ex.getMessage());
            return null;
        }
        // A genuine, non-disconnect I/O error: fall back to the standard 500 envelope.
        return handleUnexpected(ex, request);
    }

    /**
     * Whether the throwable (or any of its causes) is a client-side connection
     * drop — broken pipe / connection reset / connection aborted — as opposed to a
     * real server-side I/O fault. Matches the Tomcat {@code ClientAbortException}
     * and the OS-level socket messages seen when an SSE/download client goes away.
     */
    private boolean isClientDisconnect(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String type = t.getClass().getSimpleName();
            if ("ClientAbortException".equals(type)) {
                return true;
            }
            String message = t.getMessage();
            if (message != null) {
                String m = message.toLowerCase(Locale.ROOT);
                if (m.contains("broken pipe")
                        || m.contains("connection reset")
                        || m.contains("connection was aborted")
                        || m.contains("aborted by the software in your host machine")
                        || m.contains("an existing connection was forcibly closed")) {
                    return true;
                }
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    /** Fallback for any unhandled exception. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception for {} {}", request.getMethod(), request.getRequestURI(), ex);
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase(),
                "INTERNAL_ERROR",
                "An unexpected error occurred.",
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    // ---------------------------------------------------------------------------------
    // Framework client errors.
    //
    // A catch-all @ExceptionHandler(Exception.class) is consulted BEFORE Spring's own
    // 4xx mapping, so without these every malformed body, missing parameter or wrong
    // method was reported as an HTTP 500 with an ERROR stack trace in the log. They are
    // written straight to the response (like the 401/403 handlers) so a request that
    // only accepts a non-JSON type (SSE, PDF) still gets a readable body.
    // ---------------------------------------------------------------------------------

    /** The body is not valid JSON, or a value has the wrong type (for example an unknown enum). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public void handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request,
                                     HttpServletResponse response) throws IOException {
        log.debug("Unreadable request body for {} {}: {}", request.getMethod(), request.getRequestURI(),
                ex.getMessage());
        writeJsonError(response, request, HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
                "The request body could not be read. Check the values and try again.");
    }

    /** A required query parameter is missing. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public void handleMissingParameter(MissingServletRequestParameterException ex, HttpServletRequest request,
                                       HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.BAD_REQUEST, "MISSING_PARAMETER",
                "Missing required parameter '" + ex.getParameterName() + "'.");
    }

    /** A required multipart part (an uploaded file) is missing. */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public void handleMissingPart(MissingServletRequestPartException ex, HttpServletRequest request,
                                  HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.BAD_REQUEST, "MISSING_PART",
                "Missing required part '" + ex.getRequestPartName() + "'.");
    }

    /** A bean-validation failure on a path or query value (not a request body). */
    @ExceptionHandler(ConstraintViolationException.class)
    public void handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request,
                                          HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "One or more values are invalid.");
    }

    /** The URL exists but not for this HTTP method. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public void handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request,
                                         HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "This operation does not support " + request.getMethod() + ".");
    }

    /** The request body is in a content type the endpoint does not accept. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public void handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request,
                                            HttpServletResponse response) throws IOException {
        writeJsonError(response, request, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "The request content type is not supported.");
    }

    /** No handler and no static file for the address (for example a probe of a removed endpoint). */
    @ExceptionHandler(NoResourceFoundException.class)
    public void handleNoResource(NoResourceFoundException ex, HttpServletRequest request,
                                 HttpServletResponse response) throws IOException {
        log.debug("No resource for {} {}", request.getMethod(), request.getRequestURI());
        writeJsonError(response, request, HttpStatus.NOT_FOUND, "NOT_FOUND",
                "The requested resource was not found.");
    }

    /** A {@code ResponseStatusException} thrown from a controller keeps its own status. */
    @ExceptionHandler(ResponseStatusException.class)
    public void handleResponseStatus(ResponseStatusException ex, HttpServletRequest request,
                                     HttpServletResponse response) throws IOException {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String reason = ex.getReason() == null || ex.getReason().isBlank()
                ? status.getReasonPhrase() : ex.getReason();
        writeJsonError(response, request, status, "REQUEST_ERROR", reason);
    }

    private String formatFieldError(FieldError fe) {
        return fe.getField() + ": " + fe.getDefaultMessage();
    }
}
