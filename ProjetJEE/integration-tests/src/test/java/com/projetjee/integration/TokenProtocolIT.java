package com.projetjee.integration;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 3.3 de bout en bout : 5 microservices philosophes qui s'échangent demandes et jetons en HTTP.
class TokenProtocolIT {

    @Test
    void fivePhilosophersOverHttp_broadcast_transfer_mutualExclusion_fairness() throws Exception {
        try (Cluster cluster = new Cluster().startMonitor()) {
            List<Integer> ports = cluster.startPhilosophers(5, "token", 0, 20);
            RestClient p0 = RestClient.create("http://localhost:" + ports.get(0));

            // Diffusion : P0 finit par voir dans sa file des demandes venues des autres.
            assertThat(Await.until(() -> pendingAuthors(p0).stream().anyMatch(id -> id != 0), 5000))
                    .as("P0 a reçu des demandes des autres philosophes").isTrue();

            // Transfert : P0 finit par détenir un jeton qui n'était pas le sien au départ (F1).
            assertThat(Await.until(() -> heldForks(p0).contains(1), 5000))
                    .as("le jeton de F1 est passé de P1 à P0").isTrue();

            Thread.sleep(5000);
            List<Meals.Meal> meals = Meals.of(cluster.events().allHistories());
            int min = Integer.MAX_VALUE;
            int max = 0;
            for (int p = 0; p < 5; p++) {
                int count = Meals.count(meals, p);
                min = Math.min(min, count);
                max = Math.max(max, count);
            }
            System.out.println("Jetons en HTTP : de " + min + " à " + max + " repas par philosophe");

            assertThat(Meals.neighbourOverlaps(meals, 5)).as("aucune fourchette partagée").isZero();
            assertThat(min).as("tout le monde mange").isGreaterThanOrEqualTo(10);
            assertThat(min).as("équité").isGreaterThanOrEqualTo(max / 3);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> pendingAuthors(RestClient client) {
        Map<String, Object> state = client.get().uri("/token/state").retrieve().body(Map.class);
        List<Integer> authors = new ArrayList<>();
        for (Map<String, Object> request : (List<Map<String, Object>>) state.get("pendingRequests")) {
            authors.add((Integer) request.get("philosopherId"));
        }
        return authors;
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> heldForks(RestClient client) {
        Map<String, Object> state = client.get().uri("/token/state").retrieve().body(Map.class);
        return (List<Integer>) state.get("heldForks");
    }
}
