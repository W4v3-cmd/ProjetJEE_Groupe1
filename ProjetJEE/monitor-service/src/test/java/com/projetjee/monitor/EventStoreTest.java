package com.projetjee.monitor;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class EventStoreTest {

    private final EventStore store = new EventStore();

    private static Event event(int id, EventType type, long clock) {
        return new Event(id, type, clock, Instant.now());
    }

    @Test
    void historyIsSortedByClockEvenIfEventsArriveOutOfOrder() {
        store.add(event(1, EventType.DONE, 3));
        store.add(event(1, EventType.HUNGRY, 1));
        store.add(event(1, EventType.EATING, 2));

        assertThat(store.history(1))
                .extracting(Event::type)
                .containsExactly(EventType.HUNGRY, EventType.EATING, EventType.DONE);
    }

    @Test
    void lastEventGivesCurrentState() {
        store.add(event(2, EventType.HUNGRY, 1));
        store.add(event(2, EventType.EATING, 2));

        assertThat(store.lastEvent(2)).get().extracting(Event::type).isEqualTo(EventType.EATING);
        assertThat(store.lastEvent(99)).isEmpty();
    }

    @Test
    void philosophersAreKeptSeparate() {
        store.add(event(0, EventType.HUNGRY, 1));
        store.add(event(1, EventType.HUNGRY, 1));

        assertThat(store.allHistories()).containsOnlyKeys(0, 1);
        assertThat(store.history(0)).hasSize(1);
    }

    @Test
    void detectsMissingClocks() {
        store.add(event(3, EventType.HUNGRY, 4));
        store.add(event(3, EventType.HUNGRY, 7));

        assertThat(store.missingClocks(3)).containsExactly(5L, 6L);
    }

    @Test
    void concurrentAddsLoseNoEvent() throws InterruptedException {
        int philosophers = 10;
        int eventsEach = 1000;
        ExecutorService pool = Executors.newFixedThreadPool(philosophers);
        CountDownLatch start = new CountDownLatch(1);

        for (int p = 0; p < philosophers; p++) {
            int id = p;
            pool.submit(() -> {
                start.await();
                for (long c = 1; c <= eventsEach; c++) {
                    store.add(event(id, EventType.HUNGRY, c));
                }
                return null;
            });
        }
        start.countDown();   // tous les threads démarrent en même temps
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        for (int p = 0; p < philosophers; p++) {
            List<Event> history = store.history(p);
            assertThat(history).hasSize(eventsEach);
            assertThat(store.missingClocks(p)).isEmpty();
        }
    }
}
