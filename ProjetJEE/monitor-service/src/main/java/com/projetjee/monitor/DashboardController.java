package com.projetjee.monitor;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Controller
public class DashboardController {

    private static final int RECENT_EVENTS = 8;

    // Une place à table : l'état vient du dernier événement du philosophe (null s'il n'a encore rien envoyé).
    public record Seat(int id, EventType state, int meals, List<Event> recent) {

        public String stateClass() {
            return state == null ? "absent" : state.name().toLowerCase();
        }

        public String stateLabel() {
            return label(state);
        }
    }

    private final EventStore store;

    public DashboardController(EventStore store) {
        this.store = store;
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        Map<Integer, List<Event>> histories = store.allHistories();
        int n = histories.isEmpty() ? 0 : Collections.max(histories.keySet()) + 1;

        List<Seat> seats = new ArrayList<>();
        for (int id = 0; id < n; id++) {
            List<Event> events = histories.getOrDefault(id, List.of());
            EventType state = events.isEmpty() ? null : events.get(events.size() - 1).type();
            int meals = (int) events.stream().filter(e -> e.type() == EventType.EATING).count();
            List<Event> recent = new ArrayList<>(events.subList(Math.max(0, events.size() - RECENT_EVENTS), events.size()));
            Collections.reverse(recent);   // le plus récent en premier
            seats.add(new Seat(id, state, meals, recent));
        }

        // La fourchette f est entre le philosophe f et le philosophe f + 1 : elle est utilisée si l'un des deux mange.
        List<Boolean> forksInUse = new ArrayList<>();
        for (int f = 0; f < n; f++) {
            forksInUse.add(seats.get(f).state() == EventType.EATING || seats.get((f + 1) % n).state() == EventType.EATING);
        }

        model.addAttribute("histories", histories);
        model.addAttribute("n", n);
        model.addAttribute("seats", seats);
        model.addAttribute("forks", forksInUse);
        model.addAttribute("eating", count(seats, EventType.EATING));
        model.addAttribute("hungry", count(seats, EventType.HUNGRY));
        model.addAttribute("thinking", count(seats, EventType.DONE));
        return "dashboard";
    }

    // DONE = a fini de manger, donc pense.
    public static String label(EventType type) {
        if (type == null) {
            return "pas encore arrivé";
        }
        return switch (type) {
            case HUNGRY -> "[X] A faim";
            case EATING -> "[V] Mange";
            case DONE -> "[...] Pense";
        };
    }

    private static long count(List<Seat> seats, EventType state) {
        return seats.stream().filter(s -> s.state() == state).count();
    }
}
