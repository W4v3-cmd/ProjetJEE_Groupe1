package com.projetjee.philosopher;

import com.projetjee.common.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class MonitorClient {

    private static final Logger log = LoggerFactory.getLogger(MonitorClient.class);

    private final RestClient restClient;

    public MonitorClient(@Value("${monitor.url}") String monitorUrl) {
        this.restClient = RestClient.builder().baseUrl(monitorUrl).build();
    }

    public void send(Event event) {
        try {
            restClient.post().uri("/events").body(event).retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            // Le moniteur est éteint ou injoignable : le philosophe ne doit pas s'arrêter pour autant.
            log.warn("Moniteur injoignable, événement perdu : {}", event);
        }
    }
}
