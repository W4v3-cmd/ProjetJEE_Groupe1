package com.projetjee.philosopher.token;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

// N philosophes qui suivent le protocole par jetons sur un réseau simulé.
// Pendant chaque repas, on compte combien de philosophes utilisent chaque fourchette :
// si ce nombre dépasse 1, l'exclusion mutuelle est violée.
class TokenTable implements AutoCloseable {

    final int n;
    final InMemoryNetwork network = new InMemoryNetwork();
    final List<TokenNode> nodes = new ArrayList<>();
    final AtomicIntegerArray users;
    final AtomicIntegerArray meals;
    final AtomicInteger violations = new AtomicInteger();
    private final List<Thread> threads = new ArrayList<>();

    TokenTable(int n) {
        this.n = n;
        users = new AtomicIntegerArray(n);
        meals = new AtomicIntegerArray(n);
        for (int id = 0; id < n; id++) {
            List<Integer> peers = new ArrayList<>();
            for (int p = 0; p < n; p++) {
                if (p != id) {
                    peers.add(p);
                }
            }
            TokenNode node = new TokenNode(id, id, peers, network.transportFor(id),
                    Executors.newScheduledThreadPool(2), 20);
            nodes.add(node);
            network.nodes.put(id, node);
        }
    }

    void start() {
        for (int id = 0; id < n; id++) {
            int me = id;
            Thread t = new Thread(() -> dine(me), "philosophe-" + id);
            threads.add(t);
            t.start();
        }
    }

    private void dine(int id) {
        int left = id;
        int right = (id + 1) % n;
        TokenNode node = nodes.get(id);
        try {
            while (!Thread.currentThread().isInterrupted()) {
                Thread.sleep(ThreadLocalRandom.current().nextInt(0, 3));   // penser
                node.acquire(left, right);
                if (users.incrementAndGet(left) > 1 | users.incrementAndGet(right) > 1) {
                    violations.incrementAndGet();
                }
                Thread.sleep(ThreadLocalRandom.current().nextInt(1, 4));   // manger
                users.decrementAndGet(left);
                users.decrementAndGet(right);
                meals.incrementAndGet(id);
                node.release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    int[] mealsSnapshot() {
        int[] result = new int[n];
        for (int i = 0; i < n; i++) {
            result[i] = meals.get(i);
        }
        return result;
    }

    @Override
    public void close() throws InterruptedException {
        threads.forEach(Thread::interrupt);
        for (Thread t : threads) {
            t.join(2000);
        }
        nodes.forEach(TokenNode::close);
    }
}
