package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.admin.service.SystemSettingsService;
import com.nure.rehabequipment.events.service.OperationalReadiness.Snapshot;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@Slf4j
public class ReadinessMonitor {
    private static final String CACHE_KEY = "rehab:readiness:v1";
    private static final TypeReference<List<Snapshot>> FLEET = new TypeReference<>() {};

    public record Frame(String type, List<Snapshot> equipment, List<Long> removed) {}

    private final OperationalReadiness readiness;
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;
    private final SystemSettingsService settings;
    private Map<Long, Snapshot> previous = Map.of();
    private boolean cacheAvailable = true;

    public ReadinessMonitor(OperationalReadiness readiness, StringRedisTemplate redis,
            JsonMapper json, ApplicationEventPublisher events,
            SystemSettingsService settings) {
        this.readiness = readiness;
        this.redis = redis;
        this.json = json;
        this.events = events;
        this.settings = settings;
    }

    public Frame current() {
        if (settings.readinessCacheEnabled()) {
            try {
                var cached = redis.opsForValue().get(CACHE_KEY);
                if (cached != null) return new Frame("snapshot", json.readValue(cached, FLEET), List.of());
            } catch (RuntimeException unavailable) {
                // A missing or unreadable cache falls back to the committed projection.
            }
        }
        return new Frame("snapshot", readiness.fleet(), List.of());
    }

    @Scheduled(fixedDelayString = "${rehab.readiness.poll-ms}", initialDelayString = "${rehab.readiness.poll-ms}")
    public void refresh() {
        var fleet = readiness.fleet();
        var current = fleet.stream().collect(Collectors.toMap(Snapshot::equipmentItemId, Function.identity()));
        var changed = fleet.stream()
                .filter(item -> !item.equals(previous.get(item.equipmentItemId()))).toList();
        var removed = previous.keySet().stream().filter(id -> !current.containsKey(id)).sorted().toList();
        previous = current;
        if (settings.readinessCacheEnabled()) {
            try {
                redis.opsForValue().set(CACHE_KEY, json.writeValueAsString(fleet), Duration.ofSeconds(5));
                if (!cacheAvailable) log.info("Readiness cache recovered");
                cacheAvailable = true;
            } catch (RuntimeException unavailable) {
                if (cacheAvailable) log.warn("Readiness cache unavailable. Using PostgreSQL projection.");
                cacheAvailable = false;
            }
        }
        if (!changed.isEmpty() || !removed.isEmpty())
            events.publishEvent(new Frame("update", changed, removed));
    }
}
