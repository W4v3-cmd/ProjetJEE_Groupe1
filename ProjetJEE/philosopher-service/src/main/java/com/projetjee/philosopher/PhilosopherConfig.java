package com.projetjee.philosopher;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PhilosopherConfig {

    @Bean
    public Philosopher philosopher(@Value("${philosopher.id}") int id,
                                   MonitorClient monitor,
                                   @Value("${philosopher.min-duration-ms}") long minDurationMs,
                                   @Value("${philosopher.max-duration-ms}") long maxDurationMs) {
        return new Philosopher(id, monitor, minDurationMs, maxDurationMs);
    }

    // Lance la boucle du philosophe dans son propre thread, une fois l'application démarrée.
    // Sinon la boucle infinie bloquerait le démarrage de Spring.
    @Bean
    @ConditionalOnProperty(name = "philosopher.autostart", havingValue = "true", matchIfMissing = true)
    public ApplicationRunner startPhilosopher(Philosopher philosopher, @Value("${philosopher.id}") int id) {
        return args -> new Thread(philosopher, "philosopher-" + id).start();
    }
}
