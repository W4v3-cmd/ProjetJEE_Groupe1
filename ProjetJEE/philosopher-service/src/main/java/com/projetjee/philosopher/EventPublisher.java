package com.projetjee.philosopher;

import com.projetjee.common.Event;

// Comment le philosophe envoie ses événements : en HTTP au moniteur (MonitorClient)
// ou dans un topic Kafka (KafkaEventPublisher), selon events.transport.
public interface EventPublisher {

    void publish(Event event);
}
