package com.projetjee.philosopher;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// autostart=false : on vérifie que l'application démarre sans lancer la boucle infinie du philosophe
class PhilosopherApplicationTests {

    @SpringBootTest(properties = "philosopher.autostart=false")
    @org.junit.jupiter.api.Nested
    class FreeMode {
        @Autowired
        Forks forks;

        @Test
        void usesNoForks() {
            assertThat(forks).isInstanceOf(NoForks.class);
        }
    }

    @SpringBootTest(properties = {"philosopher.autostart=false", "philosopher.mode=supervised"})
    @org.junit.jupiter.api.Nested
    class SupervisedMode {
        @Autowired
        Forks forks;

        @Test
        void usesSupervisedForks() {
            assertThat(forks).isInstanceOf(SupervisedForks.class);
        }
    }

    @SpringBootTest(properties = {"philosopher.autostart=false", "philosopher.mode=pair"})
    @org.junit.jupiter.api.Nested
    class PairMode {
        @Autowired
        Forks forks;

        @Test
        void usesPairForks() {
            assertThat(forks).isInstanceOf(PairForks.class);
        }
    }
}
