package com.projetjee.philosopher;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class PhilosopherTest {

    private final MonitorClient monitor = mock(MonitorClient.class);
    private final Philosopher philosopher = new Philosopher(3, monitor, 0, 0); // durées à 0 : test instantané

    private List<Event> sentEvents(int count) {
        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(monitor, times(count)).send(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void oneCycleSendsHungryEatingDoneInOrder() throws InterruptedException {
        philosopher.cycle();

        assertThat(sentEvents(3))
                .extracting(Event::type)
                .containsExactly(EventType.HUNGRY, EventType.EATING, EventType.DONE);
    }

    @Test
    void clockStartsAtOneAndIncreasesAcrossCycles() throws InterruptedException {
        philosopher.cycle();
        philosopher.cycle();

        assertThat(sentEvents(6)).extracting(Event::clock).containsExactly(1L, 2L, 3L, 4L, 5L, 6L);
    }

    @Test
    void eventsCarryThePhilosopherId() throws InterruptedException {
        philosopher.cycle();

        assertThat(sentEvents(3)).extracting(Event::philosopherId).containsOnly(3);
    }
}
