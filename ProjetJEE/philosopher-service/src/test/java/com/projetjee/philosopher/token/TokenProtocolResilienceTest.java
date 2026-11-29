package com.projetjee.philosopher.token;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 4 (tests de résilience) : messages perdus, jetons reçus en double, philosophe coupé du réseau.
class TokenProtocolResilienceTest {

    @Test
    void lostMessagesAndDuplicatedTokens() throws Exception {
        try (TokenTable table = new TokenTable(5)) {
            table.network.lostMessageRate = 0.3;   // 30 % des demandes et fins de repas disparaissent
            table.network.lostAckRate = 0.3;       // 30 % des jetons sont renvoyés alors qu'ils sont déjà arrivés
            table.start();
            Thread.sleep(4000);

            int[] meals = table.mealsSnapshot();
            System.out.println("Avec pertes, repas en 4 s : " + Arrays.toString(meals));
            assertThat(table.violations.get()).as("jamais deux jetons pour la même fourchette").isZero();
            assertThat(Arrays.stream(meals).boxed().toList()).allMatch(m -> m >= 5);
        }
    }

    @Test
    void philosopherCutOffThenBack() throws Exception {
        try (TokenTable table = new TokenTable(5)) {
            table.start();
            Thread.sleep(500);

            table.network.down.add(2);                 // P2 ne reçoit ni n'envoie plus rien
            Thread.sleep(800);
            table.network.down.remove(2);              // retour sur le réseau
            int[] afterRecovery = table.mealsSnapshot();
            Thread.sleep(2000);
            int[] end = table.mealsSnapshot();

            System.out.println("Après coupure de P2 : " + Arrays.toString(afterRecovery) + " -> " + Arrays.toString(end));
            assertThat(table.violations.get()).isZero();
            for (int i = 0; i < 5; i++) {
                assertThat(end[i]).as("P%d remange après le retour de P2", i).isGreaterThan(afterRecovery[i]);
            }
        }
    }
}
