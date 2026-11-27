package com.projetjee.integration;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 5 de bout en bout : P0 est le Master, les autres philosophes sont les Workers, tout passe en HTTP.
class GraphIT {

    // Les philosophes ne mangent pas pendant ces tests : on ne teste que le calcul sur le graphe.
    private static final List<String> NOT_DINING = List.of("philosopher.autostart=false");

    @SuppressWarnings("unchecked")
    private static Map<String, Object> post(RestClient master, String uri) {
        return master.post().uri(uri).retrieve().body(Map.class);
    }

    @Test
    void degreesAndReachabilityOverHttp() {
        try (Cluster cluster = new Cluster()) {
            List<Integer> ports = cluster.startPhilosophers(4, "free", 0, 0, i -> NOT_DINING);
            RestClient master = RestClient.create("http://localhost:" + ports.get(0));

            Map<String, Object> degrees = post(master, "/graph/master/degrees?nodes=20000&edges=100000&seed=1");
            assertThat(degrees.get("workers")).isEqualTo(3);
            assertThat(degrees.get("correct")).as("même résultat que le calcul séquentiel").isEqualTo(true);

            for (int[] pair : new int[][]{{0, 1}, {3, 19999}, {10, 20}, {7, 7}}) {
                Map<String, Object> reach = post(master,
                        "/graph/master/reachability?nodes=20000&edges=22000&seed=2&source=" + pair[0] + "&target=" + pair[1]);
                assertThat(reach.get("correct")).as("%d -> %d", pair[0], pair[1]).isEqualTo(true);
            }
        }
    }

    @Test
    void deadWorkerTasksAreReassigned() {
        try (Cluster cluster = new Cluster()) {
            List<Integer> ports = cluster.startPhilosophers(4, "free", 0, 0, i -> NOT_DINING);
            RestClient master = RestClient.create("http://localhost:" + ports.get(0));
            cluster.stopPhilosopher(2);   // un Worker tombe en panne

            Map<String, Object> degrees = post(master, "/graph/master/degrees?nodes=20000&edges=100000&seed=3&partitions=6");
            assertThat(degrees.get("correct")).isEqualTo(true);
            assertThat((Integer) degrees.get("reassignments")).isPositive();

            Map<String, Object> reach = post(master, "/graph/master/reachability?nodes=20000&edges=60000&seed=4&source=0&target=19999");
            assertThat(reach.get("correct")).isEqualTo(true);
            assertThat((Integer) reach.get("reassignments")).isPositive();
        }
    }

    @Test
    void slowWorkerTasksAreReassigned() {
        try (Cluster cluster = new Cluster()) {
            List<Integer> ports = cluster.startPhilosophers(4, "free", 0, 0, i -> i == 1
                    ? List.of("philosopher.autostart=false", "graph.worker.delay-ms=3000")   // P1 répond en 3 s
                    : List.of("philosopher.autostart=false", "graph.task-timeout-ms=500"));
            RestClient master = RestClient.create("http://localhost:" + ports.get(0));

            Map<String, Object> degrees = post(master, "/graph/master/degrees?nodes=20000&edges=100000&seed=5&partitions=6");
            assertThat(degrees.get("correct")).isEqualTo(true);
            assertThat((Integer) degrees.get("reassignments")).isPositive();
            assertThat((Integer) degrees.get("distributedMs")).as("on n'a pas attendu le Worker lent").isLessThan(3000);
        }
    }
}
