package com.projetjee.philosopher;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Choisit la façon d'obtenir les fourchettes selon philosopher.mode (une par partie de l'énoncé).
@Configuration
public class PhilosopherConfig {

    @Value("${philosopher.id}")
    private int id;

    @Value("${philosopher.count}")
    private int count;

    @Value("${philosopher.retry-delay-ms}")
    private long retryDelayMs;

    @Bean
    public Philosopher philosopher(MonitorClient monitor, Forks forks,
                                   @Value("${philosopher.min-duration-ms}") long minDurationMs,
                                   @Value("${philosopher.max-duration-ms}") long maxDurationMs) {
        return new Philosopher(id, monitor, forks, minDurationMs, maxDurationMs);
    }

    // Partie 1
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "free", matchIfMissing = true)
    public Forks noForks() {
        return new NoForks();
    }

    // Partie 2
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "supervised")
    public Forks supervisedForks(SupervisorClient supervisor) {
        return new SupervisedForks(id, leftFork(), rightFork(), supervisor, retryDelayMs);
    }

    // Parties 3.1 et 3.2
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "pair")
    public Forks pairForks(SupervisorClient supervisor) {
        return new PairForks(id, leftFork(), rightFork(), supervisor, retryDelayMs);
    }

    // Fourchette gauche du philosophe i = i, fourchette droite = (i + 1) % N
    int leftFork() {
        return id;
    }

    int rightFork() {
        return (id + 1) % count;
    }
}
