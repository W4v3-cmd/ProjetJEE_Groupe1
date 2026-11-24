package com.projetjee.monitor;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DashboardController.class)
class DashboardControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventStore store;

    @Test
    void showsCurrentStateOfEachPhilosopher() throws Exception {
        when(store.allHistories()).thenReturn(Map.of(
                1, List.of(new Event(1, EventType.HUNGRY, 1, Instant.now()),
                           new Event(1, EventType.EATING, 2, Instant.now()))));

        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Philosophe 1")))
                .andExpect(content().string(containsString("[V] Mange")));
    }

    @Test
    void showsMessageWhenNoEvent() throws Exception {
        when(store.allHistories()).thenReturn(Map.of());

        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Aucun événement")));
    }
}
