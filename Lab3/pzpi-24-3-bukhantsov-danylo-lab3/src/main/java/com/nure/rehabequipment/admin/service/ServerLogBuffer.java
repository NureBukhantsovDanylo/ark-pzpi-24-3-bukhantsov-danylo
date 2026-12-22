package com.nure.rehabequipment.admin.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;

import com.nure.rehabequipment.admin.dto.AdminDtos.ServerLogEntryView;
import com.nure.rehabequipment.shared.ApiException;
import com.nure.rehabequipment.shared.People;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

@Component
public class ServerLogBuffer {
    private static final int CAPACITY = 500;
    private static final int MAX_MESSAGE_LENGTH = 4096;
    private static final Set<String> LEVELS = Set.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR");

    private final Deque<ServerLogEntryView> buffer = new ArrayDeque<>(CAPACITY);
    private final ReentrantLock lock = new ReentrantLock();
    private final AtomicLong sequence = new AtomicLong(0);
    private AppenderBase<ILoggingEvent> appender;

    @PostConstruct
    void attach() {
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) return;
        var root = context.getLogger(Logger.ROOT_LOGGER_NAME);
        appender =
                new AppenderBase<>() {
                    @Override
                    protected void append(ILoggingEvent event) {
                        record(event);
                    }
                };
        appender.setName("REHAB_ADMIN_BUFFER_" + System.identityHashCode(this));
        appender.setContext(context);
        appender.start();
        root.addAppender(appender);
    }

    @PreDestroy
    void detach() {
        if (appender == null) return;
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            context.getLogger(Logger.ROOT_LOGGER_NAME).detachAppender(appender);
        }
        appender.stop();
        appender = null;
    }

    private void record(ILoggingEvent event) {
        String message = Objects.toString(event.getFormattedMessage(), "");
        if (message.length() > MAX_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_MESSAGE_LENGTH);
        }
        var mdc = event.getMDCPropertyMap();
        String requestId = mdc == null ? null : mdc.get("requestId");
        var entry =
                new ServerLogEntryView(
                        sequence.incrementAndGet(),
                        Instant.ofEpochMilli(event.getTimeStamp()),
                        event.getLevel().toString(),
                        Objects.toString(event.getLoggerName(), ""),
                        Objects.toString(event.getThreadName(), ""),
                        requestId,
                        message);
        lock.lock();
        try {
            if (buffer.size() == CAPACITY) buffer.removeFirst();
            buffer.addLast(entry);
        } finally {
            lock.unlock();
        }
    }

    public List<ServerLogEntryView> recent(
            String level, String requestId, String loggerFilter, int limit) {
        People.require("access.manage");
        Level minimum = parseLevel(level);
        String reqFilter = requestId == null || requestId.isBlank() ? null : requestId.strip();
        String logFilter =
                loggerFilter == null || loggerFilter.isBlank()
                        ? null
                        : loggerFilter.strip().toLowerCase(Locale.ROOT);
        var result = new ArrayList<ServerLogEntryView>(Math.min(limit, CAPACITY));
        lock.lock();
        try {
            var it = buffer.descendingIterator();
            while (it.hasNext() && result.size() < limit) {
                var entry = it.next();
                if (minimum != null && !Level.toLevel(entry.level()).isGreaterOrEqual(minimum))
                    continue;
                if (reqFilter != null && !reqFilter.equals(entry.requestId())) continue;
                if (logFilter != null
                        && !entry.logger().toLowerCase(Locale.ROOT).contains(logFilter)) continue;
                result.add(entry);
            }
        } finally {
            lock.unlock();
        }
        return result;
    }

    private static Level parseLevel(String level) {
        if (level == null || level.isBlank()) return null;
        String upper = level.strip().toUpperCase(Locale.ROOT);
        if (!LEVELS.contains(upper))
            throw ApiException.bad("Unsupported log level. Allowed: TRACE, DEBUG, INFO, WARN, ERROR.");
        return Level.toLevel(upper);
    }
}
