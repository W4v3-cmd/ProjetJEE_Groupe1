package com.projetjee.integration;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 1 de bout en bout : de vrais philosophes envoient leurs événements au vrai moniteur.
class FreePhilosophersIT {

    @Test
    void eventsReachTheMonitorAndNeighboursCanEatTogether() throws Exception {
        try (Cluster cluster = new Cluster().startMonitor()) {
            cluster.startPhilosophers(5, "free", 20, 100);
            Thread.sleep(3000);

            List<Meals.Meal> meals = Meals.of(cluster.events().allHistories());
            assertThat(cluster.events().allHistories()).containsOnlyKeys(0, 1, 2, 3, 4);
            assertThat(Meals.neighbourOverlaps(meals, 5))
                    .as("sans ressource partagée, des voisins mangent en même temps")
                    .isPositive();
        }
    }
}
