package com.projetjee.philosopher;

import com.projetjee.common.Event;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// Partie 6 : les événements partent dans un topic Kafka au lieu d'un appel HTTP direct.
// Le philosophe n'attend pas le moniteur : si celui-ci est arrêté, les événements attendent dans Kafka.
// Clé du message = id du philosophe : Kafka garde l'ordre des messages d'une même clé.
@Component
@ConditionalOnProperty(name = "events.transport", havingValue = "kafka")
public class KafkaEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final String topic;

    public KafkaEventPublisher(KafkaTemplate<String, String> kafka, JsonMapper json,
                               @Value("${events.kafka.topic}") String topic) {
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
    }

    @Override
    public void publish(Event event) {
        kafka.send(topic, String.valueOf(event.philosopherId()), json.writeValueAsString(event))
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.warn("Kafka injoignable, événement perdu : {}", event);
                    }
                });
    }

    // Crée le topic s'il n'existe pas encore (3 partitions : les philosophes se répartissent dessus selon leur id).
    @Bean
    static NewTopic philosopherEventsTopic(@Value("${events.kafka.topic}") String topic) {
        return TopicBuilder.name(topic).partitions(3).replicas(1).build();
    }
}
