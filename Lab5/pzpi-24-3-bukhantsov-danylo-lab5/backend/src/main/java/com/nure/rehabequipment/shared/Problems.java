package com.nure.rehabequipment.shared;

import io.micrometer.core.instrument.MeterRegistry;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.sql.SQLException;
import java.util.*;

@RestControllerAdvice
public class Problems extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(Problems.class);
    private final MeterRegistry meters;

    public Problems(MeterRegistry meters) {
        this.meters = meters;
    }

    public static ProblemDetail problem(ApiException e, String path) {
        var problem = ProblemDetail.forStatusAndDetail(e.status, e.getMessage());
        problem.setType(URI.create("urn:rehab:problem:" + e.code.replace('_', '-')));
        problem.setInstance(URI.create(path));
        problem.setProperty("code", e.code);
        if (e.code.equals("reservation_overlap")) problem.setTitle("Equipment already reserved");
        return problem;
    }

    @ExceptionHandler(ApiException.class)
    public ProblemDetail handle(
            ApiException e, HttpServletRequest request, HttpServletResponse response) {
        if (e.status == HttpStatus.UNAUTHORIZED) response.setHeader("WWW-Authenticate", "Bearer");
        if (e.status == HttpStatus.TOO_MANY_REQUESTS) response.setHeader("Retry-After", "60");
        return problem(e, request.getRequestURI());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        var result = problem(ApiException.bad("One or more fields are invalid."), path(request));
        result.setProperty(
                "errors",
                e.getBindingResult().getFieldErrors().stream()
                        .map(
                                f ->
                                        Map.of(
                                                "field",
                                                f.getField(),
                                                "message",
                                                Objects.toString(f.getDefaultMessage(), "invalid")))
                        .toList());
        return handleExceptionInternal(e, result, headers, status, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail malformed(Exception e, HttpServletRequest request) {
        return problem(
                ApiException.bad("Check the request fields, parameter types and required headers."),
                request.getRequestURI());
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null
                        || !problem.getProperties().containsKey("code"))) {
            var code =
                    switch (status.value()) {
                        case 400 -> "invalid_request";
                        case 404 -> "not_found";
                        case 405 -> "method_not_allowed";
                        case 415 -> "unsupported_media_type";
                        default -> "http_" + status.value();
                    };
            problem.setType(URI.create("urn:rehab:problem:" + code.replace('_', '-')));
            problem.setInstance(URI.create(path(request)));
            problem.setProperty("code", code);
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static String path(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }

    @ExceptionHandler({
        OptimisticLockingFailureException.class,
        jakarta.persistence.OptimisticLockException.class
    })
    public ProblemDetail stale(Exception e, HttpServletRequest request) {
        return problem(Preconditions.stale(), request.getRequestURI());
    }

    @ExceptionHandler({
        DataIntegrityViolationException.class,
        org.hibernate.exception.ConstraintViolationException.class,
        org.hibernate.exception.DataException.class
    })
    public ProblemDetail integrity(Exception e, HttpServletRequest request) {
        Throwable cause = e;
        while (cause != null && !(cause instanceof SQLException)) cause = cause.getCause();
        String state = cause instanceof SQLException sql ? sql.getSQLState() : "";
        String message = cause == null ? "" : Objects.toString(cause.getMessage(), "");
        ApiException error =
                switch (state) {
                    case "23P01" ->
                            message.contains("reservations_no_active_overlap")
                                    ? ApiException.conflict(
                                            "reservation_overlap",
                                            "The equipment already has an overlapping reservation.")
                                    : ApiException.conflict(
                                            "assignment_overlap",
                                            "This assignment overlaps an existing assignment.");
                    case "23514", "23502", "22001" ->
                            ApiException.bad("A field violates its database constraint.");
                    default ->
                            ApiException.conflict(
                                    "integrity_conflict",
                                    "A unique value or a dependent record conflicts with the operation.");
                };
        meters.counter("rehab.database.conflicts", "code", error.code).increment();
        return problem(error, request.getRequestURI());
    }

    @ExceptionHandler({
        CannotAcquireLockException.class,
        jakarta.persistence.PessimisticLockException.class,
        jakarta.persistence.LockTimeoutException.class
    })
    public ProblemDetail locked(Exception e, HttpServletRequest request) {
        return problem(
                ApiException.conflict(
                        "concurrent_update",
                        "A concurrent write prevented this operation. Retry after reading the current resource."),
                request.getRequestURI());
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception e, HttpServletRequest request) {
        log.error("Unhandled exception on {}", request.getRequestURI(), e);
        return problem(
                new ApiException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "internal_error",
                        "The server could not complete the operation."),
                request.getRequestURI());
    }
}
