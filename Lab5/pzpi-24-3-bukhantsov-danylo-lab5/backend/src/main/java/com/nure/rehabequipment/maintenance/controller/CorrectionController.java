package com.nure.rehabequipment.maintenance.controller;

import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.maintenance.service.CorrectionService;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/corrections")
public class CorrectionController {
    private final CorrectionService service;
    private final ReadService reads;

    public CorrectionController(CorrectionService service, ReadService reads) {
        this.service = service;
        this.reads = reads;
    }

    @PostMapping
    public ResponseEntity<CorrectionView> correctHistory(
            @Valid @RequestBody CorrectionCreate body) {
        var id = service.apply(body);
        return HttpResult.created(
                "admin/corrections/" + id,
                reads.result(Resource.Correction, null, id, CorrectionView.class));
    }
}
