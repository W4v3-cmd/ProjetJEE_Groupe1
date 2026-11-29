package com.projetjee.supervisor;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ForkController.class)
class ForkControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ForkTable table;

    @Test
    void forkStatusIsReturnedAsJson() throws Exception {
        when(table.holder(1)).thenReturn(3);

        mvc.perform(get("/forks/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.forkId").value(1))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.holder").value(3));
    }

    @Test
    void allForksAreListed() throws Exception {
        when(table.count()).thenReturn(2);
        when(table.holder(0)).thenReturn(4);
        when(table.holder(1)).thenReturn(null); // un mock renvoie 0 par défaut pour un Integer

        mvc.perform(get("/forks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].available").value(true));
    }

    @Test
    void acquireReturns200WhenGrantedAnd409WhenTaken() throws Exception {
        when(table.acquire(1, 0)).thenReturn(true);
        when(table.acquire(1, 1)).thenReturn(false);

        mvc.perform(post("/forks/1/acquire").param("philosopherId", "0")).andExpect(status().isOk());
        mvc.perform(post("/forks/1/acquire").param("philosopherId", "1")).andExpect(status().isConflict());
    }

    // Faille 3 vue par HTTP : avec la version naïve, rendre la fourchette d'un autre répond 200.
    @Test
    void naive_releaseByNonHolderAnswers200() throws Exception {
        when(table.release(1, 3)).thenReturn(true);

        mvc.perform(post("/forks/1/release").param("philosopherId", "3")).andExpect(status().isOk());
    }

    @Test
    void refusedReleaseAnswers403() throws Exception {
        when(table.release(1, 3)).thenReturn(false);

        mvc.perform(post("/forks/1/release").param("philosopherId", "3")).andExpect(status().isForbidden());
    }

    @Test
    void pairAcquireReturns409WhenRefused() throws Exception {
        when(table.acquireBoth(0, 1, 0)).thenReturn(false);

        mvc.perform(post("/forks/pair/acquire").param("left", "0").param("right", "1").param("philosopherId", "0"))
                .andExpect(status().isConflict());
    }

    @Test
    void unknownForkAnswers404() throws Exception {
        when(table.holder(9)).thenThrow(new UnknownForkException(9));

        mvc.perform(get("/forks/9")).andExpect(status().isNotFound());
    }
}
