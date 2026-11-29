package com.projetjee.philosopher.token;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Envoie les messages du protocole aux autres philosophes en HTTP (routes /token/*, voir docs/api.md).
public class HttpTransport implements Transport {

    private final Map<Integer, RestClient> clients = new HashMap<>();

    // peerUrls.get(i) = adresse du philosophe i
    public HttpTransport(List<String> peerUrls) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(Duration.ofSeconds(2));
        for (int i = 0; i < peerUrls.size(); i++) {
            clients.put(i, RestClient.builder().baseUrl(peerUrls.get(i)).requestFactory(factory).build());
        }
    }

    @Override
    public boolean sendRequest(int to, TokenRequest request) {
        return post(to, "/token/request", request);
    }

    @Override
    public boolean sendRelease(int to, TokenRelease release) {
        return post(to, "/token/release", release);
    }

    @Override
    public boolean sendToken(int to, TokenTransfer transfer) {
        return post(to, "/token/transfer", transfer);
    }

    private boolean post(int to, String uri, Object body) {
        try {
            return clients.get(to).post().uri(uri).body(body)
                    .exchange((request, response) -> response.getStatusCode().is2xxSuccessful());
        } catch (RestClientException e) {
            return false;   // pair injoignable : TokenNode réessaiera plus tard
        }
    }
}
