package com.projetjee.supervisor;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 2 (et 3.1) : ces tests passent quand la faille se produit, c'est voulu.
class NaiveForkTableFlawsTest {

    private static final int N = 5;

    // Faille 1 : chacun prend sa fourchette gauche, puis attend la droite en gardant la gauche.
    @Test
    void naive_allTakeLeftFork_deadlock() throws Exception {
        ForkTable table = new ForkTable(N);
        CountDownLatch everyoneHasLeft = new CountDownLatch(N);
        ExecutorService pool = Executors.newFixedThreadPool(N);
        List<Future<Boolean>> gotRight = new ArrayList<>();

        for (int p = 0; p < N; p++) {
            int id = p;
            gotRight.add(pool.submit(() -> {
                table.acquire(id, id);                        // fourchette gauche
                everyoneHasLeft.countDown();
                everyoneHasLeft.await();
                long end = System.currentTimeMillis() + 500;
                while (System.currentTimeMillis() < end) {    // on essaie la droite pendant 500 ms
                    if (table.acquire((id + 1) % N, id)) {
                        return true;
                    }
                    Thread.sleep(10);
                }
                return false;
            }));
        }

        for (Future<Boolean> f : gotRight) {
            assertThat(f.get(5, TimeUnit.SECONDS)).as("personne n'obtient sa fourchette droite").isFalse();
        }
        pool.shutdownNow();
    }

    // Faille 2 : un autre thread passe entre "disponible ?" et "je prends", et deux philosophes ont la même fourchette.
    @Test
    void naive_sameForkGrantedTwice() throws Exception {
        int doubleGrants = 0;
        for (int run = 0; run < 100; run++) {
            ForkTable table = Races.slowNaiveTable(N);
            if (Races.bothTrue(() -> table.acquire(0, 0), () -> table.acquire(0, 1))) {
                doubleGrants++;
            }
        }
        assertThat(doubleGrants).as("nombre de doubles attributions sur 100 essais").isPositive();
    }

    // Faille 3 : n'importe qui peut rendre une fourchette qu'il ne tient pas.
    @Test
    void naive_releaseByNonHolderIsAccepted() {
        ForkTable table = new ForkTable(N);
        table.acquire(1, 0);                      // P0 tient F1

        assertThat(table.release(1, 3)).isTrue(); // P3 la "rend" à sa place
        assertThat(table.acquire(1, 1)).isTrue(); // P1 l'obtient alors que P0 mange toujours avec
    }

    // Faille 4 : aucun contrôle de cohérence, un philosophe peut accumuler des fourchettes qui ne sont pas les siennes.
    @Test
    void naive_noConsistencyCheck() {
        ForkTable table = new ForkTable(N);

        assertThat(table.acquire(4, 2)).isTrue();
        assertThat(table.acquire(0, 2)).isTrue();
        assertThat(table.acquire(2, 2)).isTrue();  // P2 tient 3 fourchettes, dont 2 qui ne le concernent pas
    }

    // Partie 3.1 : même en demandant les deux fourchettes d'un coup, sans verrou la fourchette partagée F1
    // peut être donnée à P0 (F0, F1) et à P1 (F1, F2) en même temps.
    @Test
    void naive_pairRequestStillRaces() throws Exception {
        int doubleGrants = 0;
        for (int run = 0; run < 100; run++) {
            ForkTable table = Races.slowNaiveTable(N);
            if (Races.bothTrue(() -> table.acquireBoth(0, 1, 0), () -> table.acquireBoth(1, 2, 1))) {
                doubleGrants++;
            }
        }
        assertThat(doubleGrants).as("F1 donnée à P0 et P1 en même temps").isPositive();
    }
}
