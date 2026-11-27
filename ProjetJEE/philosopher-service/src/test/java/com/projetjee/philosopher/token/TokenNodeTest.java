package com.projetjee.philosopher.token;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Partie 3.3 : règles du protocole testées une par une, avec un Transport mocké.
class TokenNodeTest {

    private final Transport transport = mock(Transport.class);
    private TokenNode node0;
    private Thread hungry;

    @BeforeEach
    void setUp() {
        when(transport.sendRequest(anyInt(), any())).thenReturn(true);
        when(transport.sendRelease(anyInt(), any())).thenReturn(true);
        when(transport.sendToken(anyInt(), any())).thenReturn(true);
        node0 = newNode(0);
    }

    @AfterEach
    void tearDown() {
        if (hungry != null) {
            hungry.interrupt();
        }
        node0.close();
    }

    private TokenNode newNode(int id) {
        return new TokenNode(id, id, List.of(1, 2, 3, 4).stream().map(p -> (p + id) % 5).toList(),
                transport, Executors.newSingleThreadScheduledExecutor(), 50);
    }

    // Lance acquire() dans un thread, puisqu'il bloque tant qu'on n'a pas les deux jetons.
    private void becomeHungry(TokenNode node, int first, int second) {
        hungry = new Thread(() -> {
            try {
                node.acquire(first, second);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        hungry.start();
    }

    @Test
    void startsWithTheTokenOfItsOwnFork() {
        assertThat(node0.heldForks()).containsExactly(0);
    }

    @Test
    void lamportClockJumpsAfterTheReceivedTimestamp() {
        node0.onRequest(new TokenRequest(3, 10, 3, 4));

        assertThat(node0.clock()).isEqualTo(11);
    }

    @Test
    void idleNodeGivesItsTokenToTheRequester() {
        node0.onRequest(new TokenRequest(4, 1, 4, 0));

        verify(transport, timeout(1000)).sendToken(eq(4), argThat(t -> t.forkId() == 0 && t.seq() == 1));
        assertThat(node0.heldForks()).isEmpty();
    }

    @Test
    void acquireBroadcastsItsTimestampedRequestToEveryPeer() {
        becomeHungry(node0, 0, 1);

        for (int peer = 1; peer < 5; peer++) {
            verify(transport, timeout(1000).atLeastOnce())
                    .sendRequest(eq(peer), argThat(r -> r.philosopherId() == 0 && r.timestamp() == 1 && r.needs(1)));
        }
    }

    @Test
    void hungryNodeWithOlderRequestKeepsItsToken() throws InterruptedException {
        becomeHungry(node0, 0, 1);                       // demande de P0 : horodatage 1
        Thread.sleep(100);
        node0.onRequest(new TokenRequest(4, 5, 4, 0));   // P4, plus récente

        verify(transport, after(300).never()).sendToken(eq(4), any());
        assertThat(node0.heldForks()).contains(0);
    }

    @Test
    void hungryNodeWithYoungerRequestYieldsItsToken() throws InterruptedException {
        TokenNode node2 = newNode(2);
        becomeHungry(node2, 2, 3);                       // demande de P2 : horodatage 1
        Thread.sleep(100);
        node2.onRequest(new TokenRequest(1, 1, 1, 2));   // P1, même horodatage, plus petit id : plus prioritaire

        verify(transport, timeout(1000)).sendToken(eq(1), argThat(t -> t.forkId() == 2));
        node2.close();
    }

    @Test
    void duplicateTokenIsIgnored() {
        node0.onRequest(new TokenRequest(1, 2, 1, 2));
        TokenTransfer token = new TokenTransfer(1, 1, 2, 3);

        node0.onToken(token);       // P0 n'en a pas besoin : il le passe à P1 (seq 2)
        node0.onToken(token);       // la même copie arrive une deuxième fois

        verify(transport, timeout(1000)).sendToken(eq(1), argThat(t -> t.forkId() == 1 && t.seq() == 2));
        verify(transport, after(200).times(1)).sendToken(eq(1), any());
        assertThat(node0.heldForks()).doesNotContain(1);
    }

    @Test
    void noTokenLeavesDuringAMealButAllPendingOnesLeaveAfter() throws InterruptedException {
        node0.onToken(new TokenTransfer(1, 1, 1, 1));    // P0 a maintenant F0 et F1
        node0.acquire(0, 1);                             // il mange tout de suite
        node0.onRequest(new TokenRequest(1, 1, 1, 2));   // demande plus ancienne de P1, pendant le repas

        verify(transport, after(200).never()).sendToken(anyInt(), any());

        node0.release();

        verify(transport, timeout(1000)).sendToken(eq(1), argThat(t -> t.forkId() == 1));
        for (int peer = 1; peer < 5; peer++) {
            verify(transport, timeout(1000)).sendRelease(eq(peer), argThat(r -> r.philosopherId() == 0));
        }
    }

    @Test
    void lateRequestAlreadyServedIsIgnored() {
        node0.onRelease(new TokenRelease(4, 5, 6));
        node0.onRequest(new TokenRequest(4, 5, 4, 0));   // arrive après sa fin de repas

        verify(transport, after(200).never()).sendToken(anyInt(), any());
        assertThat(node0.pendingRequests()).isEmpty();
    }

    @Test
    void unwantedTokenTriggersARepeatOfTheLastRelease() throws InterruptedException {
        node0.onToken(new TokenTransfer(1, 1, 1, 1));
        node0.acquire(0, 1);
        node0.release();
        verify(transport, timeout(1000).times(1)).sendRelease(eq(3), any());

        // P3 a raté la fin de repas et envoie à P0 un jeton dont il n'a plus besoin
        node0.onToken(new TokenTransfer(3, 1, 3, 20));

        verify(transport, timeout(1000).times(2)).sendRelease(eq(3), any());
    }

    @Test
    void failedTokenTransferIsRetried() {
        when(transport.sendToken(eq(4), any())).thenReturn(false, false, true);

        node0.onRequest(new TokenRequest(4, 1, 4, 0));

        verify(transport, timeout(2000).times(3)).sendToken(eq(4), any());
    }
}
