package com.projetjee.monitor;

import com.projetjee.common.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

// Partie 6 : le moniteur lit aussi les événements dans le topic Kafka (events.kafka.enabled=true).
// Comme il trie par clock, peu importe que les messages arrivent en retard ou après un redémarrage.
@Component
@ConditionalOnProperty(name = "events.kafka.enabled", havingValue = "true")
public class KafkaEventListener {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventListener.class);

    private final EventStore store;
    private final JsonMapper json;

    public KafkaEventListener(EventStore store, JsonMapper json) {
        this.store = store;
        this.json = json;
    }

    @KafkaListener(topics = "${events.kafka.topic}")
    public void onMessage(String message) {
        try {
            Event event = json.readValue(message, Event.class);
            if (EventController.isValid(event)) {
                store.add(event);
            } else {
                log.warn("Événement Kafka invalide ignoré : {}", message);
            }
        } catch (JacksonException e) {
            log.warn("Message Kafka illisible ignoré : {}", message);
        }
    }
}
