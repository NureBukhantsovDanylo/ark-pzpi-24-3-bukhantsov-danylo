package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.events.dto.IngestionDtos.*;
import com.nure.rehabequipment.events.repository.DeviceSyncRepository.Anchor;
import com.nure.rehabequipment.events.service.DeviceSyncService.CaptureTime;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Validator;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.IntStream;

@Service
public class BatchIngestion {
    private final EventService events;
    private final DeviceSyncService sync;
    private final Validator validator;

    public BatchIngestion(EventService events, DeviceSyncService sync, Validator validator) {
        this.events = events;
        this.sync = sync;
        this.validator = validator;
    }

    public BatchAck receive(List<IncomingEvent> batch) {
        var actor = People.current();
        if (!actor.device()) People.require("booking.manage");
        if (batch.stream().anyMatch(event -> event == null || event.eventId() == null))
            throw ApiException.bad("Every event must have an eventId.");
        Map<UUID, Anchor> anchors = actor.device() ? sync.anchors(actor.id(), batch) : Map.of();
        record Pending(int index, IncomingEvent event, CaptureTime time, boolean valid) {}
        var pending = IntStream.range(0, batch.size()).mapToObj(index -> {
            var event = batch.get(index);
            boolean valid = validator.validate(event).isEmpty();
            return new Pending(index, event, valid ? DeviceSyncService.captureTime(event, anchors) : null, valid);
        }).sorted(Comparator.comparing(p -> p.time() == null ? null : p.time().at(),
                Comparator.nullsLast(Comparator.naturalOrder()))).toList();
        var results = new EventAck[batch.size()];
        for (var entry : pending) {
            results[entry.index()] = events.submitIncoming(entry.event(), entry.time(), entry.valid());
        }
        return new BatchAck(List.of(results));
    }
}
