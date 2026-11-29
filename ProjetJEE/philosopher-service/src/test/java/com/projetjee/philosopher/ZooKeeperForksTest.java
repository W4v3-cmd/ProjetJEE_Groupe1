package com.projetjee.philosopher;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.ExponentialBackoffRetry;
import org.apache.curator.test.TestingServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 3.4 : les fourchettes sont des verrous distribués ZooKeeper. Serveur ZooKeeper embarqué (TestingServer).
class ZooKeeperForksTest {

    private TestingServer server;
    private final List<CuratorFramework> clients = new ArrayList<>();

    @BeforeEach
    void startZooKeeper() throws Exception {
        server = new TestingServer(true);
    }

    @AfterEach
    void stopZooKeeper() throws Exception {
        clients.forEach(CuratorFramework::close);
        server.close();
    }

    // Un client par philosophe, comme si chacun était un microservice séparé.
    private CuratorFramework newClient() throws InterruptedException {
        CuratorFramework client = CuratorFrameworkFactory.newClient(server.getConnectString(), new ExponentialBackoffRetry(100, 3));
        client.start();
        client.blockUntilConnected(5, TimeUnit.SECONDS);
        clients.add(client);
        return client;
    }

    @Test
    void fivePhilosophers_mutualExclusion_noDeadlock() throws Exception {
        int n = 5;
        AtomicIntegerArray users = new AtomicIntegerArray(n);
        AtomicIntegerArray meals = new AtomicIntegerArray(n);
        AtomicInteger violations = new AtomicInteger();
        List<Thread> threads = new ArrayList<>();

        for (int id = 0; id < n; id++) {
            int left = id;
            int right = (id + 1) % n;
            int me = id;
            ZooKeeperForks forks = new ZooKeeperForks(newClient(), left, right);
            Thread t = new Thread(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        Thread.sleep(ThreadLocalRandom.current().nextInt(0, 3));   // penser
                        forks.take();
                        if (users.incrementAndGet(left) > 1 | users.incrementAndGet(right) > 1) {
                            violations.incrementAndGet();
                        }
                        Thread.sleep(ThreadLocalRandom.current().nextInt(1, 4));   // manger
                        users.decrementAndGet(left);
                        users.decrementAndGet(right);
                        meals.incrementAndGet(me);
                        forks.putDown();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            threads.add(t);
            t.start();
        }

        Thread.sleep(3000);
        threads.forEach(Thread::interrupt);
        for (Thread t : threads) {
            t.join(2000);
        }

        int[] result = new int[n];
        for (int i = 0; i < n; i++) {
            result[i] = meals.get(i);
        }
        System.out.println("ZooKeeper, repas par philosophe en 3 s : " + Arrays.toString(result));
        assertThat(violations.get()).isZero();
        assertThat(Arrays.stream(result).boxed().toList()).allMatch(m -> m >= 20);
    }

    // Différence clé avec les jetons : si un philosophe "plante" en tenant ses fourchettes, sa session ZooKeeper
    // se ferme, ses verrous (nœuds éphémères) disparaissent, et les autres peuvent manger.
    @Test
    void crashedPhilosopherReleasesItsForksAutomatically() throws Exception {
        CuratorFramework crashing = newClient();
        ZooKeeperForks p0 = new ZooKeeperForks(crashing, 0, 1);
        ZooKeeperForks p1 = new ZooKeeperForks(newClient(), 1, 2);
        p0.take();

        Thread waiting = new Thread(() -> {
            try {
                p1.take();
                p1.putDown();   // un verrou Curator se rend depuis le thread qui l'a pris
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        waiting.start();
        waiting.join(300);
        assertThat(waiting.isAlive()).as("P1 attend F1, tenue par P0").isTrue();

        clients.remove(crashing);
        crashing.close();             // P0 tombe en panne sans rendre ses fourchettes

        waiting.join(5000);
        assertThat(waiting.isAlive()).as("P1 a obtenu F1 après la panne de P0").isFalse();
    }
}
