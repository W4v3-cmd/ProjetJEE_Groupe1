package com.projetjee.philosopher;

import com.projetjee.common.ForkStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// Appelle le supervisor-service (contrat : docs/api.md).
// En cas de panne du superviseur, toutes les méthodes répondent "non" au lieu de lancer une exception.
@Component
public class SupervisorClient {

    private static final Logger log = LoggerFactory.getLogger(SupervisorClient.class);

    private final RestClient restClient;

    @Autowired
    public SupervisorClient(@Value("${supervisor.url}") String supervisorUrl) {
        this(Http.builder(supervisorUrl));
    }

    // Utilisé par les tests pour brancher un faux serveur (MockRestServiceServer).
    SupervisorClient(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    public boolean isAvailable(int forkId) {
        try {
            ForkStatus status = restClient.get().uri("/forks/{id}", forkId).retrieve().body(ForkStatus.class);
            return status != null && status.available();
        } catch (RestClientException e) {
            log.warn("Superviseur injoignable : {}", e.getMessage());
            return false;
        }
    }

    public boolean acquire(int forkId, int philosopherId) {
        return post("/forks/{id}/acquire?philosopherId={p}", forkId, philosopherId);
    }

    public boolean release(int forkId, int philosopherId) {
        return post("/forks/{id}/release?philosopherId={p}", forkId, philosopherId);
    }

    public boolean acquirePair(int left, int right, int philosopherId) {
        return post("/forks/pair/acquire?left={l}&right={r}&philosopherId={p}", left, right, philosopherId);
    }

    public boolean releasePair(int left, int right, int philosopherId) {
        return post("/forks/pair/release?left={l}&right={r}&philosopherId={p}", left, right, philosopherId);
    }

    // true si le superviseur répond 2xx, false s'il refuse (409, 403...) ou s'il est injoignable.
    private boolean post(String uri, Object... variables) {
        try {
            return restClient.post().uri(uri, variables)
                    .exchange((request, response) -> response.getStatusCode().is2xxSuccessful());
        } catch (RestClientException e) {
            log.warn("Superviseur injoignable : {}", e.getMessage());
            return false;
        }
    }
}
