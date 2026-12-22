package com.nure.rehabequipment.events.controller;

import com.nure.rehabequipment.events.dto.IngestionDtos.*;
import com.nure.rehabequipment.events.service.BatchIngestion;
import com.nure.rehabequipment.events.service.DeviceSyncService;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class IngestionController {
    private final BatchIngestion ingestion;
    private final DeviceSyncService sync;

    public IngestionController(BatchIngestion ingestion, DeviceSyncService sync) {
        this.ingestion = ingestion;
        this.sync = sync;
    }

    @PostMapping("/events")
    public EventAck ingestEvent(@RequestBody IncomingEvent body) {
        return ingestion.receive(List.of(body)).events().getFirst();
    }

    @PostMapping("/events/batch")
    public BatchAck ingestBatch(@Valid @RequestBody EventBatch body) {
        return ingestion.receive(body.events());
    }

    @PostMapping("/devices/sync")
    public DeviceSync synchronizeDevice(@Valid @RequestBody SyncRequest body) {
        return sync.synchronize(body);
    }
}
