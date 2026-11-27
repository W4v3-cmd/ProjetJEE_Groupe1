package com.projetjee.philosopher;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatCode;

class MonitorClientTest {

    @Test
    void unreachableMonitorDoesNotThrow() {
        MonitorClient client = new MonitorClient("http://localhost:1"); // aucun serveur sur ce port

        assertThatCode(() -> client.publish(new Event(0, EventType.HUNGRY, 1, Instant.now())))
                .doesNotThrowAnyException();
    }
}
