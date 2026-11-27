package com.projetjee.supervisor;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 3.2 : les mêmes scénarios que NaiveForkTableFlawsTest, mais avec le verrou. Les failles disparaissent.
class LockedForkTableTest {

    private static final int N = 5;

    @Test
    void locked_sameForkNeverGrantedTwice() throws Exception {
        for (int run = 0; run < 100; run++) {
            ForkTable table = Races.slowLockedTable(N);
            assertThat(Races.bothTrue(() -> table.acquire(0, 0), () -> table.acquire(0, 1))).isFalse();
        }
    }

    @Test
    void locked_sharedForkNeverGrantedToTwoPairs() throws Exception {
        for (int run = 0; run < 100; run++) {
            ForkTable table = Races.slowLockedTable(N);
            assertThat(Races.bothTrue(() -> table.acquireBoth(0, 1, 0), () -> table.acquireBoth(1, 2, 1))).isFalse();
        }
    }

    @Test
    void locked_releaseByNonHolderIsRefused() {
        ForkTable table = new LockedForkTable(N);
        table.acquireBoth(0, 1, 0);

        assertThat(table.release(1, 3)).isFalse();
        assertThat(table.releaseBoth(0, 1, 3)).isFalse();
        assertThat(table.holder(1)).isEqualTo(0);
        assertThat(table.releaseBoth(0, 1, 0)).isTrue();
    }

    // Demander les deux fourchettes d'un coup, de façon atomique, supprime l'interblocage :
    // 5 philosophes mangent 200 fois chacun, sans jamais partager une fourchette.
    @Test
    void locked_pairRequests_noDeadlockAndMutualExclusion() throws Exception {
        ForkTable table = new LockedForkTable(N);
        AtomicIntegerArray users = new AtomicIntegerArray(N);   // nombre de philosophes qui utilisent chaque fourchette
        AtomicInteger violations = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(N);

        for (int p = 0; p < N; p++) {
            int id = p;
            int left = id;
            int right = (id + 1) % N;
            pool.submit(() -> {
                for (int meal = 0; meal < 200; meal++) {
                    while (!table.acquireBoth(left, right, id)) {
                        Thread.onSpinWait();
                    }
                    if (users.incrementAndGet(left) > 1 | users.incrementAndGet(right) > 1) {
                        violations.incrementAndGet();
                    }
                    users.decrementAndGet(left);
                    users.decrementAndGet(right);
                    table.releaseBoth(left, right, id);
                }
                return null;
            });
        }
        pool.shutdown();

        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).as("tout le monde a fini de manger").isTrue();
        assertThat(violations.get()).isZero();
    }
}
