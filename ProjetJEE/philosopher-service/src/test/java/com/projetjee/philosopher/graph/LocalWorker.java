package com.projetjee.philosopher.graph;

import java.util.concurrent.atomic.AtomicInteger;

// Faux Worker en mémoire : il fait le vrai calcul, mais peut être lent ou tomber en panne.
class LocalWorker implements WorkerClient {

    private final String name;
    private final DegreeWorker worker = new DegreeWorker();
    volatile long delayMs = 0;
    volatile int failAfterCalls = Integer.MAX_VALUE;   // tombe en panne à partir de cet appel
    final AtomicInteger calls = new AtomicInteger();

    LocalWorker(String name) {
        this.name = name;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public DegreeResult degrees(DegreeTask task) {
        beforeCall();
        return worker.degrees(task);
    }

    @Override
    public void load(String partitionKey, PartitionData data) {
        beforeCall();
        worker.load(partitionKey, data);
    }

    @Override
    public int[] bfsStep(BfsStep step) {
        beforeCall();
        int[] result = worker.bfsStep(step);
        if (result == null) {
            throw new IllegalStateException("partition inconnue");
        }
        return result;
    }

    private void beforeCall() {
        if (calls.incrementAndGet() > failAfterCalls) {
            throw new IllegalStateException(name + " est en panne");
        }
        if (delayMs > 0) {
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
