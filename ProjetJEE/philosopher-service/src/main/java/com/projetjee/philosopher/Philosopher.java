package com.projetjee.philosopher;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

public class Philosopher implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(Philosopher.class);

    private final int id;
    private final MonitorClient monitor;
    private final long minDurationMs;
    private final long maxDurationMs;

    // Horloge logique locale. Seul le thread du philosophe la modifie, un long suffit.
    private long clock = 0;

    public Philosopher(int id, MonitorClient monitor, long minDurationMs, long maxDurationMs) {
        this.id = id;
        this.monitor = monitor;
        this.minDurationMs = minDurationMs;
        this.maxDurationMs = maxDurationMs;
    }

    @Override
    public void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                cycle();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Un tour complet : penser, avoir faim, manger.
    void cycle() throws InterruptedException {
        pause();              // penser
        emit(EventType.HUNGRY);
        emit(EventType.EATING);
        pause();              // manger
        emit(EventType.DONE);
    }

    private void emit(EventType type) {
        clock++; // on incrémente AVANT d'envoyer (voir docs/api.md)
        log.info("P{} {} (clock={})", id, type, clock);
        monitor.send(new Event(id, type, clock, Instant.now()));
    }

    private void pause() throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextLong(minDurationMs, maxDurationMs + 1));
    }
}
