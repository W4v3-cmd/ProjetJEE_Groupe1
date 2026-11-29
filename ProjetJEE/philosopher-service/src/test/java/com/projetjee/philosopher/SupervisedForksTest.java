package com.projetjee.philosopher;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Partie 2, côté philosophe.
class SupervisedForksTest {

    private final SupervisorClient supervisor = mock(SupervisorClient.class);
    private final SupervisedForks forks = new SupervisedForks(2, 2, 3, supervisor, 1);

    @Test
    void takesLeftForkThenRightFork() throws InterruptedException {
        when(supervisor.isAvailable(anyInt())).thenReturn(true);
        when(supervisor.acquire(anyInt(), anyInt())).thenReturn(true);

        forks.take();

        InOrder order = inOrder(supervisor);
        order.verify(supervisor).isAvailable(2);
        order.verify(supervisor).acquire(2, 2);
        order.verify(supervisor).isAvailable(3);
        order.verify(supervisor).acquire(3, 2);
    }

    @Test
    void retriesUntilTheForkIsFree() throws InterruptedException {
        when(supervisor.isAvailable(2)).thenReturn(false, false, true);
        when(supervisor.isAvailable(3)).thenReturn(true);
        when(supervisor.acquire(anyInt(), anyInt())).thenReturn(true);

        forks.take();

        verify(supervisor, times(3)).isAvailable(2);
    }

    @Test
    void putDownReleasesBothForks() {
        forks.putDown();

        verify(supervisor).release(2, 2);
        verify(supervisor).release(3, 2);
    }

    // Faille 5 : superviseur éteint. Le client répond toujours "non", le philosophe reste bloqué dans take()
    // sans erreur (seulement des warnings dans les logs).
    @Test
    void naive_supervisorDown_philosopherStaysBlocked() throws InterruptedException {
        when(supervisor.isAvailable(anyInt())).thenReturn(false);
        Thread philosopher = new Thread(() -> {
            try {
                forks.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        philosopher.start();
        philosopher.join(500);

        assertThat(philosopher.isAlive()).as("toujours bloqué après 500 ms").isTrue();
        philosopher.interrupt();
    }
}
