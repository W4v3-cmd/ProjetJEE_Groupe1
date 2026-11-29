package com.projetjee.philosopher;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// Lance la boucle du philosophe dans son propre thread une fois l'application démarrée
// (sinon la boucle infinie bloquerait le démarrage de Spring), et l'arrête quand l'application s'arrête.
@Component
@ConditionalOnProperty(name = "philosopher.autostart", havingValue = "true", matchIfMissing = true)
public class PhilosopherRunner implements ApplicationRunner, DisposableBean {

    private final Philosopher philosopher;
    private final int id;
    private Thread thread;

    public PhilosopherRunner(Philosopher philosopher, @Value("${philosopher.id}") int id) {
        this.philosopher = philosopher;
        this.id = id;
    }

    @Override
    public void run(ApplicationArguments args) {
        thread = new Thread(philosopher, "philosopher-" + id);
        thread.start();
    }

    @Override
    public void destroy() {
        if (thread != null) {
            thread.interrupt();
        }
    }
}
