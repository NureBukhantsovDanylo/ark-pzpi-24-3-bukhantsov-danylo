package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.admin.service.SystemSettingsService;
import com.nure.rehabequipment.events.dto.IngestionDtos;
import com.nure.rehabequipment.events.dto.IngestionDtos.*;
import com.nure.rehabequipment.events.repository.DeviceSyncRepository;
import com.nure.rehabequipment.events.repository.DeviceSyncRepository.Anchor;
import com.nure.rehabequipment.events.repository.EventStreamRepository;
import com.nure.rehabequipment.events.repository.ReadinessFactsRepository;
import com.nure.rehabequipment.shared.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class DeviceSyncService {
    public record CaptureTime(Instant at, TimeQuality quality) {}

    private final DeviceSyncRepository sync;
    private final EventService events;
    private final EventStreamRepository stream;
    private final ReadinessFactsRepository facts;
    private final Locks locks;
    private final Clock clock;
    private final SystemSettingsService settings;

    public DeviceSyncService(DeviceSyncRepository sync, EventService events, EventStreamRepository stream,
            ReadinessFactsRepository facts, Locks locks, Clock clock,
            SystemSettingsService settings) {
        this.sync = sync;
        this.events = events;
        this.stream = stream;
        this.facts = facts;
        this.locks = locks;
        this.clock = clock;
        this.settings = settings;
    }

    @Transactional
    public DeviceSync synchronize(SyncRequest request) {
        var actor = People.current();
        if (!actor.device()) throw ApiException.denied();
        locks.topology(false);
        Instant now = Times.micro(clock.instant());
        var assignment = events.moduleAt(actor.id(), now);
        long item = assignment.getEquipmentItem().getId();
        var itemFacts = facts.at(item, 0, now);
        if (!itemFacts.itemActive()) throw ApiException.missing();
        Instant utc = request.utcNow();
        if (utc == null || Duration.between(utc, now).abs().compareTo(settings.maxFutureSkew()) > 0) utc = now;
        sync.remember(actor.id(), request.bootId(), utc.minusMillis(request.uptimeMs()), false);
        var badges = sync.badges(now);
        Long holder = stream.stateAt(item, now, true).holder();
        String holderBadge = badges.stream().filter(badge -> Objects.equals(badge.staffId(), holder))
                .findFirst().map(DeviceSyncRepository.Badge::uid).orElse(null);
        return new DeviceSync(item, now, badges.stream().map(DeviceSyncRepository.Badge::uid).toList(),
                holder != null, holderBadge, itemFacts.minimum());
    }

    @Transactional
    public Map<UUID, Anchor> anchors(long module, List<IncomingEvent> batch) {
        var byBoot = new LinkedHashMap<UUID, List<IncomingEvent>>();
        for (var event : batch) {
            if (event.bootId() != null && validUptime(event.uptimeMs()))
                byBoot.computeIfAbsent(event.bootId(), key -> new ArrayList<>()).add(event);
        }
        var result = new HashMap<UUID, Anchor>();
        Instant now = Times.micro(clock.instant());
        Instant boundary = now;
        // Walk FIFO boot groups backwards. Cold-boot estimates leave each older group before its successor.
        for (var boot : byBoot.reversed().entrySet()) {
            long maxUptime = boot.getValue().stream().mapToLong(IncomingEvent::uptimeMs).max().orElseThrow();
            var observedEpoch = boot.getValue().stream()
                    .filter(event -> Boolean.TRUE.equals(event.ntpSynced()) && event.occurredAt() != null
                            && !event.occurredAt().isBefore(Instant.EPOCH)
                            && !event.occurredAt().isAfter(now.plus(settings.maxFutureSkew())))
                    .min(Comparator.comparingLong(IncomingEvent::uptimeMs))
                    .map(event -> event.occurredAt().minusMillis(event.uptimeMs()));
            Instant latest = boundary.minusMillis(1);
            var anchor = sync.anchor(module, boot.getKey()).orElseGet(() ->
                    sync.remember(module, boot.getKey(), observedEpoch.orElseGet(() -> latest.minusMillis(maxUptime)),
                            observedEpoch.isEmpty()));
            result.put(boot.getKey(), anchor);
            if (anchor.epochAtZero().isBefore(boundary)) boundary = anchor.epochAtZero();
        }
        return result;
    }

    static CaptureTime captureTime(IncomingEvent event, Map<UUID, Anchor> anchors) {
        if (!Boolean.FALSE.equals(event.ntpSynced()))
            return event.occurredAt() == null ? null
                    : new CaptureTime(Times.micro(event.occurredAt()), TimeQuality.CLIENT);
        var anchor = event.bootId() == null ? null : anchors.get(event.bootId());
        if (anchor == null || !validUptime(event.uptimeMs()) || event.sequence() == null)
            return null;
        return new CaptureTime(Times.micro(anchor.epochAtZero().plusMillis(event.uptimeMs())),
                anchor.estimated() ? TimeQuality.ESTIMATED : TimeQuality.BOOT_ANCHORED);
    }

    private static boolean validUptime(Long value) {
        return value != null && value >= 0 && value <= IngestionDtos.MAX_UPTIME_MS;
    }
}
