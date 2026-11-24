package com.projetjee.monitor;

import com.projetjee.common.Event;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;

// Plusieurs philosophes écrivent en même temps (un thread par requête HTTP) : structures thread-safe.
// Les événements sont rangés par clock et non par ordre d'arrivée, car les requêtes peuvent arriver dans le désordre.
@Service
public class EventStore {

    // id du philosophe -> (clock -> événement)
    private final Map<Integer, ConcurrentSkipListMap<Long, Event>> eventsByPhilosopher = new ConcurrentHashMap<>();

    public void add(Event event) {
        eventsByPhilosopher
                .computeIfAbsent(event.philosopherId(), id -> new ConcurrentSkipListMap<>())
                .put(event.clock(), event);
    }

    public List<Event> history(int philosopherId) {
        var events = eventsByPhilosopher.get(philosopherId);
        return events == null ? List.of() : new ArrayList<>(events.values());
    }

    // Le dernier événement (plus grande clock) donne l'état courant du philosophe.
    public Optional<Event> lastEvent(int philosopherId) {
        var events = eventsByPhilosopher.get(philosopherId);
        if (events == null || events.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(events.lastEntry().getValue());
    }

    public Map<Integer, List<Event>> allHistories() {
        Map<Integer, List<Event>> result = new TreeMap<>();
        eventsByPhilosopher.forEach((id, events) -> result.put(id, new ArrayList<>(events.values())));
        return result;
    }
}
