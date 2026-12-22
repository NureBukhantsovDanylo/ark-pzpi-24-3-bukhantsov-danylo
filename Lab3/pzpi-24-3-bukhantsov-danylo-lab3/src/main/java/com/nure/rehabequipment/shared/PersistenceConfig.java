package com.nure.rehabequipment.shared;

import org.springframework.context.annotation.*;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

import java.time.Clock;
import java.util.Optional;

@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "auditTime")
public class PersistenceConfig {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    DateTimeProvider auditTime(Clock clock) {
        return () -> Optional.of(Times.micro(clock.instant()));
    }
}
