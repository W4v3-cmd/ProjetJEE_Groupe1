package com.projetjee.supervisor;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// Outils communs aux tests de concurrence du superviseur.
final class Races {

    private Races() {
    }

    // Tables qui attendent 1 ms entre la vérification et la modification, pour provoquer la course.
    static ForkTable slowNaiveTable(int count) {
        return new ForkTable(count) {
            @Override
            protected void betweenCheckAndSet() {
                sleepOneMs();
            }
        };
    }

    static ForkTable slowLockedTable(int count) {
        return new LockedForkTable(count) {
            @Override
            protected void betweenCheckAndSet() {
                sleepOneMs();
            }
        };
    }

    // Lance a et b exactement en même temps et renvoie true si les deux ont répondu true.
    static boolean bothTrue(Callable<Boolean> a, Callable<Boolean> b) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> fa = pool.submit(() -> { start.await(); return a.call(); });
            Future<Boolean> fb = pool.submit(() -> { start.await(); return b.call(); });
            start.countDown();
            return fa.get(5, TimeUnit.SECONDS) && fb.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void sleepOneMs() {
        try {
            Thread.sleep(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
