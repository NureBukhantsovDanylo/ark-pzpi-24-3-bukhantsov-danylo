package com.nure.rehabequipment.admin.controller;

import com.nure.rehabequipment.admin.dto.AdminDtos.*;
import com.nure.rehabequipment.admin.service.SystemSettingsService;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final SystemSettingsService settings;
    private final ReadService reads;

    public AdminController(SystemSettingsService settings, ReadService reads) {
        this.settings = settings;
        this.reads = reads;
    }

    @GetMapping("/settings")
    public ResponseEntity<SystemSettingsView> getSettings() {
        var view = settings.getSettings();
        return HttpResult.detail(view, view.version());
    }

    @PutMapping("/settings")
    public ResponseEntity<SystemSettingsView> updateSettings(
            @RequestHeader(value = "If-Match", required = false) String tag,
            @Valid @RequestBody SystemSettingsWrite body) {
        var view = settings.updateSettings(tag, body);
        return HttpResult.detail(view, view.version());
    }

    @PostMapping("/checkout-policies")
    public ResponseEntity<CheckoutPolicyView> createCheckoutPolicy(
            @Valid @RequestBody CheckoutPolicyCreate body) {
        long id = settings.createCheckoutPolicy(body);
        var view = reads.result(Resource.CheckoutPolicy, null, id, CheckoutPolicyView.class);
        return HttpResult.created("admin/checkout-policies/" + id, view);
    }
}
