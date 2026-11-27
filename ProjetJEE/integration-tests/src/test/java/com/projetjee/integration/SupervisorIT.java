package com.projetjee.integration;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import com.projetjee.philosopher.SupervisorClient;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.assertj.core.api.Assertions.assertThat;

// Parties 2 et 3.2 de bout en bout : moniteur + superviseur + 5 philosophes, en HTTP.
class SupervisorIT {

    // Partie 2 : avec la version naïve, l'interblocage finit par arriver aussi entre vrais services.
    @Test
    void naiveSupervisor_deadlockHappensOverHttp() throws Exception {
        try (Cluster cluster = new Cluster().startMonitor().startSupervisor(5, false)) {
            cluster.startPhilosophers(5, "supervised", 0, 10);

            boolean deadlocked = Await.until(() -> allHungryAndFrozen(cluster), 30_000);

            assertThat(deadlocked).as("les 5 philosophes restent bloqués en HUNGRY").isTrue();
        }
    }

    // Partie 3.2 : paires demandées d'un coup et superviseur verrouillé, plus d'interblocage ni de fourchette partagée.
    @Test
    void lockedSupervisor_mutualExclusionAndProgress() throws Exception {
        try (Cluster cluster = new Cluster().startMonitor().startSupervisor(5, true)) {
            cluster.startPhilosophers(5, "pair", 0, 20);
            Thread.sleep(5000);

            List<Meals.Meal> meals = Meals.of(cluster.events().allHistories());
            for (int p = 0; p < 5; p++) {
                assertThat(Meals.count(meals, p)).as("repas de P%d", p).isGreaterThanOrEqualTo(10);
            }
            assertThat(Meals.neighbourOverlaps(meals, 5)).isZero();
        }
    }

    // Test de concurrence HTTP : 5 clients martèlent le superviseur verrouillé en même temps.
    @Test
    void lockedSupervisor_concurrentHttpRequests_neverShareAFork() throws Exception {
        try (Cluster cluster = new Cluster().startSupervisor(5, true)) {
            SupervisorClient client = new SupervisorClient("http://localhost:" + cluster.supervisorPort);
            AtomicIntegerArray users = new AtomicIntegerArray(5);
            AtomicInteger violations = new AtomicInteger();
            ExecutorService pool = Executors.newFixedThreadPool(5);

            for (int p = 0; p < 5; p++) {
                int id = p;
                int left = id;
                int right = (id + 1) % 5;
                pool.submit(() -> {
                    for (int meal = 0; meal < 100; meal++) {
                        while (!client.acquirePair(left, right, id)) {
                            Thread.onSpinWait();
                        }
                        if (users.incrementAndGet(left) > 1 | users.incrementAndGet(right) > 1) {
                            violations.incrementAndGet();
                        }
                        users.decrementAndGet(left);
                        users.decrementAndGet(right);
                        client.releasePair(left, right, id);
                    }
                    return null;
                });
            }
            pool.shutdown();

            assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
            assertThat(violations.get()).isZero();
        }
    }

    // Résilience : le superviseur démarre en retard. Les philosophes attendent sans planter, puis mangent.
    @Test
    void philosophersWaitForALateSupervisorThenEat() throws Exception {
        try (Cluster cluster = new Cluster().startMonitor()) {
            cluster.startPhilosophers(5, "pair", 0, 20);
            Thread.sleep(1500);

            List<Meals.Meal> before = Meals.of(cluster.events().allHistories());
            assertThat(before).as("personne ne mange sans superviseur").isEmpty();

            cluster.startSupervisor(5, true);

            boolean everyoneAte = Await.until(() -> {
                List<Meals.Meal> meals = Meals.of(cluster.events().allHistories());
                for (int p = 0; p < 5; p++) {
                    if (Meals.count(meals, p) == 0) {
                        return false;
                    }
                }
                return true;
            }, 15_000);
            assertThat(everyoneAte).as("tout le monde mange une fois le superviseur arrivé").isTrue();
        }
    }

    // Interblocage : les 5 ont pour dernier événement HUNGRY, et plus aucun événement n'arrive pendant 1 s.
    private static boolean allHungryAndFrozen(Cluster cluster) {
        Map<Integer, List<Event>> before = cluster.events().allHistories();
        if (before.size() < 5 || !before.values().stream().allMatch(SupervisorIT::lastIsHungry)) {
            return false;
        }
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return total(cluster.events().allHistories()) == total(before);
    }

    private static boolean lastIsHungry(List<Event> events) {
        return !events.isEmpty() && events.get(events.size() - 1).type() == EventType.HUNGRY;
    }

    private static int total(Map<Integer, List<Event>> histories) {
        return histories.values().stream().mapToInt(List::size).sum();
    }
}
