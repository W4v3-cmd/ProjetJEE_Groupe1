package com.projetjee.philosopher;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

// Crée les clients HTTP avec des délais d'attente : un service lent ou éteint ne doit pas bloquer un philosophe indéfiniment.
final class Http {

    private Http() {
    }

    static RestClient.Builder builder(String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(Duration.ofSeconds(2));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory);
    }
}
