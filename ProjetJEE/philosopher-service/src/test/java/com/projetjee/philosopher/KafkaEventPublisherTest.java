package com.projetjee.philosopher;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaEventPublisherTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final KafkaEventPublisher publisher = new KafkaEventPublisher(kafka, JsonMapper.builder().build(), "philosopher-events");

    @Test
    void sendsTheEventAsJsonWithThePhilosopherIdAsKey() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        publisher.publish(new Event(3, EventType.EATING, 7, Instant.parse("2026-11-27T10:00:00Z")));

        verify(kafka).send(eq("philosopher-events"), eq("3"),
                argThat(json -> json.contains("\"type\":\"EATING\"") && json.contains("\"clock\":7")));
    }

    @Test
    void kafkaFailureDoesNotStopThePhilosopher() {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker absent")));

        assertThatCode(() -> publisher.publish(new Event(3, EventType.HUNGRY, 1, Instant.now())))
                .doesNotThrowAnyException();
    }
}
