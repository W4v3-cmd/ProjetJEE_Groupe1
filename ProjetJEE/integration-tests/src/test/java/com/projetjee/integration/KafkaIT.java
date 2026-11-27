package com.projetjee.integration;

import com.projetjee.common.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 6 : les philosophes publient dans Kafka, le moniteur consomme. Broker Kafka embarqué.
class KafkaIT {

    private EmbeddedKafkaBroker kafka;

    @BeforeEach
    void startKafka() {
        kafka = new EmbeddedKafkaKraftBroker(1, 3, "philosopher-events");
        kafka.afterPropertiesSet();
    }

    @AfterEach
    void stopKafka() {
        kafka.destroy();
    }

    private String[] monitorKafkaProperties() {
        return new String[]{
                "events.kafka.enabled=true",
                "events.kafka.topic=philosopher-events",
                "spring.kafka.bootstrap-servers=" + kafka.getBrokersAsString(),
                "spring.kafka.consumer.group-id=monitor-" + System.nanoTime(),
                "spring.kafka.consumer.auto-offset-reset=earliest"};
    }

    // Le moniteur démarre 3 s APRÈS les philosophes : avec HTTP, ces événements seraient perdus.
    // Avec Kafka, ils l'attendent dans le topic : il reçoit tout depuis clock = 1, sans trou.
    @Test
    void monitorStartedLateReceivesEveryEventWithoutGap() throws Exception {
        try (Cluster cluster = new Cluster()) {
            cluster.startPhilosophers(3, "free", 50, 150, i -> List.of(
                    "events.transport=kafka",
                    "events.kafka.topic=philosopher-events",
                    "spring.kafka.bootstrap-servers=" + kafka.getBrokersAsString()));
            Thread.sleep(3000);

            cluster.startMonitor(monitorKafkaProperties());

            assertThat(Await.until(() -> cluster.events().allHistories().size() == 3, 20_000)).isTrue();
            Thread.sleep(1000);
            for (Map.Entry<Integer, List<Event>> entry : cluster.events().allHistories().entrySet()) {
                List<Long> clocks = entry.getValue().stream().map(Event::clock).toList();
                assertThat(clocks.get(0)).as("P%d : on a bien reçu le tout premier événement", entry.getKey()).isEqualTo(1L);
                for (int i = 1; i < clocks.size(); i++) {
                    assertThat(clocks.get(i)).as("P%d : aucun événement perdu", entry.getKey()).isEqualTo(clocks.get(i - 1) + 1);
                }
            }
        }
    }

    // Supervision : les métriques métier du moniteur sont exposées au format Prometheus.
    @Test
    void monitorExposesPrometheusMetrics() throws Exception {
        try (Cluster cluster = new Cluster()) {
            cluster.startMonitor(monitorKafkaProperties());
            cluster.startPhilosophers(2, "free", 50, 150, i -> List.of(
                    "events.transport=kafka",
                    "events.kafka.topic=philosopher-events",
                    "spring.kafka.bootstrap-servers=" + kafka.getBrokersAsString()));
            assertThat(Await.until(() -> cluster.events().allHistories().size() == 2, 20_000)).isTrue();

            String metrics = RestClient.create("http://localhost:" + cluster.monitorPort)
                    .get().uri("/actuator/prometheus").retrieve().body(String.class);

            assertThat(metrics).contains("monitor_events_received", "monitor_philosophers_known 2.0", "jvm_memory_used_bytes");
        }
    }
}
