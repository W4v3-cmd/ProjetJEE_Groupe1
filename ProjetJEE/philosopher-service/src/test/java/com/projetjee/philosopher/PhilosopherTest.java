package com.projetjee.philosopher;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class PhilosopherTest {

    private final EventPublisher monitor = mock(EventPublisher.class);
    private final Philosopher philosopher = new Philosopher(3, monitor, new NoForks(), 0, 0); // durées à 0 : test instantané

    private List<Event> sentEvents(int count) {
        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(monitor, times(count)).publish(captor.capture());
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

    // Les fourchettes sont prises après HUNGRY et avant EATING, et rendues après DONE.
    @Test
    void forksAreTakenBetweenHungryAndEatingAndReleasedAfterDone() throws InterruptedException {
        Forks forks = mock(Forks.class);
        new Philosopher(3, monitor, forks, 0, 0).cycle();

        InOrder order = inOrder(monitor, forks);
        order.verify(monitor).publish(argThat(e -> e.type() == EventType.HUNGRY));
        order.verify(forks).take();
        order.verify(monitor).publish(argThat(e -> e.type() == EventType.EATING));
        order.verify(monitor).publish(argThat(e -> e.type() == EventType.DONE));
        order.verify(forks).putDown();
    }
}
