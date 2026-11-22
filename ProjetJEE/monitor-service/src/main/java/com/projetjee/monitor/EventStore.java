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

/**
 * Stocke en mémoire les événements reçus des philosophes.
 *
 * Plusieurs philosophes envoient leurs événements en même temps : chaque requête HTTP
 * est traitée par un thread différent. Les structures utilisées sont donc thread-safe.
 *
 * Pour chaque philosophe, les événements sont rangés par valeur d'horloge logique (clock),
 * et non par ordre d'arrivée : deux requêtes peuvent arriver dans le désordre.
 */
@Service
public class EventStore {

    /** id du philosophe -> (clock -> événement), trié automatiquement par clock. */
    private final Map<Integer, ConcurrentSkipListMap<Long, Event>> eventsByPhilosopher = new ConcurrentHashMap<>();

    /** Enregistre un événement. Un second événement avec la même clock remplace le premier. */
    public void add(Event event) {
        eventsByPhilosopher
                .computeIfAbsent(event.philosopherId(), id -> new ConcurrentSkipListMap<>())
                .put(event.clock(), event);
    }

    /** Historique d'un philosophe, trié par clock croissante. */
    public List<Event> history(int philosopherId) {
        ConcurrentSkipListMap<Long, Event> events = eventsByPhilosopher.get(philosopherId);
        return events == null ? List.of() : new ArrayList<>(events.values());
    }

    /** Dernier événement (plus grande clock) d'un philosophe : il donne son état courant. */
    public Optional<Event> lastEvent(int philosopherId) {
        ConcurrentSkipListMap<Long, Event> events = eventsByPhilosopher.get(philosopherId);
        if (events == null || events.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(events.lastEntry().getValue());
    }

    /** Historique de tous les philosophes, triés par id. */
    public Map<Integer, List<Event>> allHistories() {
        Map<Integer, List<Event>> result = new TreeMap<>();
        eventsByPhilosopher.keySet().forEach(id -> result.put(id, history(id)));
        return result;
    }

    /**
     * Valeurs de clock manquantes entre la plus petite et la plus grande reçue :
     * un trou signale un événement perdu (voir docs/api.md).
     */
    public List<Long> missingClocks(int philosopherId) {
        ConcurrentSkipListMap<Long, Event> events = eventsByPhilosopher.get(philosopherId);
        List<Long> missing = new ArrayList<>();
        if (events == null || events.isEmpty()) {
            return missing;
        }
        for (long c = events.firstKey(); c < events.lastKey(); c++) {
            if (!events.containsKey(c)) {
                missing.add(c);
            }
        }
        return missing;
    }
}
