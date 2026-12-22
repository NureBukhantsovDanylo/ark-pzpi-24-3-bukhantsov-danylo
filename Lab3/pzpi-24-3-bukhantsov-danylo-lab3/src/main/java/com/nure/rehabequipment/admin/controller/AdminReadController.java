package com.nure.rehabequipment.admin.controller;

import com.nure.rehabequipment.admin.dto.AdminDtos.*;
import com.nure.rehabequipment.admin.service.*;
import com.nure.rehabequipment.shared.*;

import io.swagger.v3.oas.annotations.*;

import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminReadController {
    private final ReadService reads;
    private final ServerLogBuffer logs;
    private final ActivityMonitoringService activity;

    public AdminReadController(
            ReadService reads, ServerLogBuffer logs, ActivityMonitoringService activity) {
        this.reads = reads;
        this.logs = logs;
        this.activity = activity;
    }

    @GetMapping("/checkout-policies")
    @Operation(summary = "List checkout policy records")
    public PageResult<CheckoutPolicyView> listCheckoutPolicy(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.CheckoutPolicy, null, query, CheckoutPolicyView.class);
    }

    @GetMapping("/checkout-policies/{id}")
    @Operation(summary = "Get checkout policy details")
    public ResponseEntity<CheckoutPolicyView> getCheckoutPolicy(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.CheckoutPolicy, null, id, CheckoutPolicyView.class);
        return HttpResult.detail(view, view.version());
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "List audit log records")
    public PageResult<AuditLogView> listAuditLog(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.AuditLog, null, query, AuditLogView.class);
    }

    @GetMapping("/audit-logs/{id}")
    @Operation(summary = "Get audit log details")
    public ResponseEntity<AuditLogView> getAuditLog(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.AuditLog, null, id, AuditLogView.class);
        return ResponseEntity.ok(view);
    }

    @GetMapping("/rejected-events")
    @Operation(summary = "List rejected event records")
    public PageResult<RejectedEventView> listRejectedEvent(
            @Parameter(hidden = true) @RequestParam Map<String, String> query) {
        return reads.list(Resource.RejectedEvent, null, query, RejectedEventView.class);
    }

    @GetMapping("/rejected-events/{id}")
    @Operation(summary = "Get rejected event details")
    public ResponseEntity<RejectedEventView> getRejectedEvent(@PathVariable @Positive long id) {
        var view = reads.visible(Resource.RejectedEvent, null, id, RejectedEventView.class);
        return ResponseEntity.ok(view);
    }

    @GetMapping("/server-logs")
    public List<ServerLogEntryView> getServerLogs(
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String requestId,
            @RequestParam(required = false) String logger,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return logs.recent(level, requestId, logger, limit);
    }

    @GetMapping("/activity")
    public ActivitySummaryView getActivitySummary(
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        return activity.summary(from, to);
    }
}
