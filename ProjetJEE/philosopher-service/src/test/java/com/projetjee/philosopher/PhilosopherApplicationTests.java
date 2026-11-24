package com.projetjee.philosopher;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// autostart=false : on vérifie que l'application démarre sans lancer la boucle infinie du philosophe
@SpringBootTest(properties = "philosopher.autostart=false")
class PhilosopherApplicationTests {

    @Test
    void contextLoads() {
    }
}
