package com.projetjee.philosopher.graph;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

public class HttpWorkerClient implements WorkerClient {

    private final String url;
    private final RestClient restClient;

    public HttpWorkerClient(String url, Duration timeout) {
        this.url = url;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    @Override
    public String name() {
        return url;
    }

    @Override
    public DegreeResult degrees(DegreeTask task) {
        return restClient.post().uri("/graph/degree").body(task).retrieve().body(DegreeResult.class);
    }

    @Override
    public void load(String partitionKey, PartitionData data) {
        restClient.put().uri("/graph/partitions/{key}", partitionKey).body(data).retrieve().toBodilessEntity();
    }

    @Override
    public int[] bfsStep(BfsStep step) {
        return restClient.post().uri("/graph/bfs-step").body(step).retrieve().body(int[].class);
    }
}
