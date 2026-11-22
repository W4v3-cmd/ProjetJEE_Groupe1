package com.projetjee.monitor;

import com.projetjee.common.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reçoit les événements envoyés par les philosophes (contrat : docs/api.md).
 */
@RestController
public class EventController {

    private static final Logger log = LoggerFactory.getLogger(EventController.class);

    private final EventStore store;

    public EventController(EventStore store) {
        this.store = store;
    }

    @PostMapping("/events")
    public ResponseEntity<Void> receive(@RequestBody Event event) {
        if (event.type() == null || event.philosopherId() < 0 || event.clock() < 1) {
            log.warn("Événement invalide rejeté : {}", event);
            return ResponseEntity.badRequest().build();
        }
        store.add(event);
        log.info("P{} {} (clock={})", event.philosopherId(), event.type(), event.clock());
        return ResponseEntity.accepted().build();
    }
}
