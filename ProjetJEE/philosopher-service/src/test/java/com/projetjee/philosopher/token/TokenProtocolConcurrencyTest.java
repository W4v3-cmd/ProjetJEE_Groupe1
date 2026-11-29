package com.projetjee.philosopher.token;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 4 (tests de concurrence) : tous les philosophes demandent à manger en même temps, en boucle.
class TokenProtocolConcurrencyTest {

    @Test
    void fivePhilosophers_mutualExclusion_noDeadlock_fairness() throws Exception {
        try (TokenTable table = new TokenTable(5)) {
            table.start();
            Thread.sleep(3000);

            int[] meals = table.mealsSnapshot();
            System.out.println("Repas par philosophe en 3 s : " + Arrays.toString(meals));

            assertThat(table.violations.get()).as("fourchette utilisée par deux philosophes").isZero();
            assertThat(Arrays.stream(meals).boxed().toList()).as("chacun a mangé : pas d'interblocage ni de famine").allMatch(m -> m >= 20);
            int min = Arrays.stream(meals).min().orElseThrow();
            int max = Arrays.stream(meals).max().orElseThrow();
            assertThat(min).as("équité : le moins servi a au moins le tiers du plus servi").isGreaterThanOrEqualTo(max / 3);
        }
    }

    // Deux philosophes qui veulent exactement les mêmes deux fourchettes.
    @Test
    void twoPhilosophersSharingBothForks() throws Exception {
        try (TokenTable table = new TokenTable(2)) {
            table.start();
            Thread.sleep(1500);

            assertThat(table.violations.get()).isZero();
            assertThat(Arrays.stream(table.mealsSnapshot()).boxed().toList()).allMatch(m -> m >= 10);
        }
    }

    @Test
    void tenPhilosophers() throws Exception {
        try (TokenTable table = new TokenTable(10)) {
            table.start();
            Thread.sleep(3000);

            assertThat(table.violations.get()).isZero();
            assertThat(Arrays.stream(table.mealsSnapshot()).boxed().toList()).allMatch(m -> m >= 10);
        }
    }
}
