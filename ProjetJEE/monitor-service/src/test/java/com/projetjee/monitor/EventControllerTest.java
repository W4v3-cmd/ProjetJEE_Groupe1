package com.projetjee.monitor;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EventController.class)
class EventControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventStore store;

    private ResultActions postEvent(String json) throws Exception {
        return mvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void validEventIsAcceptedAndStored() throws Exception {
        postEvent("""
                {"philosopherId": 2, "type": "EATING", "clock": 17, "timestamp": "2026-11-22T17:30:00Z"}
                """).andExpect(status().isAccepted());

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(store).add(captor.capture());
        Event stored = captor.getValue();
        assertThat(stored.philosopherId()).isEqualTo(2);
        assertThat(stored.type()).isEqualTo(EventType.EATING);
        assertThat(stored.clock()).isEqualTo(17);
    }

    @Test
    void eventWithoutTypeIsRejected() throws Exception {
        postEvent("""
                {"philosopherId": 2, "clock": 17}
                """).andExpect(status().isBadRequest());

        verify(store, never()).add(any());
    }

    @Test
    void unknownEventTypeIsRejected() throws Exception {
        postEvent("""
                {"philosopherId": 2, "type": "SLEEPING", "clock": 17}
                """).andExpect(status().isBadRequest());
    }

    @Test
    void clockZeroIsRejected() throws Exception {
        postEvent("""
                {"philosopherId": 2, "type": "HUNGRY", "clock": 0}
                """).andExpect(status().isBadRequest());
    }
}
