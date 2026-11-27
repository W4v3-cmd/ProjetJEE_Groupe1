package com.projetjee.monitor;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 6 : le moniteur lit les événements dans un vrai broker Kafka (embarqué pour le test).
@SpringBootTest(properties = {
        "events.kafka.enabled=true",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"})
@EmbeddedKafka(partitions = 1, topics = "philosopher-events")
class KafkaEventListenerTest {

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private EventStore store;

    @Test
    void eventsFromKafkaReachTheDashboardInClockOrder() throws Exception {
        kafka.send("philosopher-events", "4", "{\"philosopherId\":4,\"type\":\"EATING\",\"clock\":2,\"timestamp\":\"2026-11-27T10:00:01Z\"}");
        kafka.send("philosopher-events", "4", "{\"philosopherId\":4,\"type\":\"HUNGRY\",\"clock\":1,\"timestamp\":\"2026-11-27T10:00:00Z\"}");
        kafka.send("philosopher-events", "4", "pas du json");                                     // ignoré
        kafka.send("philosopher-events", "4", "{\"philosopherId\":4,\"clock\":3}");               // ignoré : pas de type

        long end = System.currentTimeMillis() + Duration.ofSeconds(20).toMillis();
        while (store.history(4).size() < 2 && System.currentTimeMillis() < end) {
            Thread.sleep(100);
        }
        Thread.sleep(500);   // laisse le temps aux deux messages invalides d'être lus (et ignorés)

        assertThat(store.history(4)).extracting(e -> e.clock()).containsExactly(1L, 2L);
    }
}
