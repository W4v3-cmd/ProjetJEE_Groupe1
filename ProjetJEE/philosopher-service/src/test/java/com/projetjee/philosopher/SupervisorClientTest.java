package com.projetjee.philosopher;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SupervisorClientTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://supervisor");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final SupervisorClient client = new SupervisorClient(builder);

    @Test
    void readsAvailabilityFromJson() {
        server.expect(requestTo("http://supervisor/forks/1"))
                .andRespond(withSuccess("{\"forkId\":1,\"available\":true,\"holder\":null}", MediaType.APPLICATION_JSON));

        assertThat(client.isAvailable(1)).isTrue();
    }

    @Test
    void acquireIsTrueOn200AndFalseOn409() {
        server.expect(requestTo("http://supervisor/forks/1/acquire?philosopherId=0"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withSuccess());
        server.expect(requestTo("http://supervisor/forks/1/acquire?philosopherId=1"))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        assertThat(client.acquire(1, 0)).isTrue();
        assertThat(client.acquire(1, 1)).isFalse();
        server.verify();
    }

    @Test
    void pairAcquireUsesOneRequest() {
        server.expect(requestTo("http://supervisor/forks/pair/acquire?left=4&right=0&philosopherId=4"))
                .andRespond(withSuccess());

        assertThat(client.acquirePair(4, 0, 4)).isTrue();
        server.verify();
    }

    @Test
    void unreachableSupervisorAnswersNo() {
        SupervisorClient down = new SupervisorClient("http://localhost:1"); // aucun serveur sur ce port

        assertThat(down.isAvailable(0)).isFalse();
        assertThat(down.acquire(0, 0)).isFalse();
    }
}
