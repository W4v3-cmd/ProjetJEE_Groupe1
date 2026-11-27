package com.projetjee.monitor;

import com.projetjee.common.EventType;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.List;

// Partie 6 : métriques métier exposées sur /actuator/prometheus, en plus des métriques techniques (JVM, HTTP).
@Component
public class MonitorMetrics {

    public MonitorMetrics(EventStore store, MeterRegistry registry) {
        Gauge.builder("monitor.events.received", () -> store.allHistories().values().stream().mapToInt(List::size).sum())
                .description("Nombre total d'événements reçus")
                .register(registry);
        Gauge.builder("monitor.philosophers.eating", () -> store.allHistories().keySet().stream()
                        .filter(id -> store.lastEvent(id).map(e -> e.type() == EventType.EATING).orElse(false))
                        .count())
                .description("Nombre de philosophes en train de manger")
                .register(registry);
        Gauge.builder("monitor.philosophers.known", () -> store.allHistories().size())
                .description("Nombre de philosophes qui ont envoyé au moins un événement")
                .register(registry);
    }
}
