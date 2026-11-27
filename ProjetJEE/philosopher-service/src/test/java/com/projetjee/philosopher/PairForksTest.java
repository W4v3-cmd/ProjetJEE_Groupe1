package com.projetjee.philosopher;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Parties 3.1 et 3.2, côté philosophe : une seule requête pour les deux fourchettes.
class PairForksTest {

    private final SupervisorClient supervisor = mock(SupervisorClient.class);
    private final PairForks forks = new PairForks(4, 4, 0, supervisor, 1);

    @Test
    void asksBothForksAtOnceUntilGranted() throws InterruptedException {
        when(supervisor.acquirePair(4, 0, 4)).thenReturn(false, true);

        forks.take();

        verify(supervisor, times(2)).acquirePair(4, 0, 4);
        verify(supervisor, never()).acquire(4, 4);   // jamais une fourchette seule
    }

    @Test
    void putDownReleasesThePair() {
        forks.putDown();

        verify(supervisor).releasePair(4, 0, 4);
    }
}
