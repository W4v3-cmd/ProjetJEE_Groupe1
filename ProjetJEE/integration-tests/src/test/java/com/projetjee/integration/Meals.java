package com.projetjee.integration;

import com.projetjee.common.Event;
import com.projetjee.common.EventType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Analyse les événements reçus par le moniteur : repas de chaque philosophe et chevauchements entre voisins.
// Le philosophe envoie EATING après avoir pris ses fourchettes et DONE avant de les rendre :
// deux voisins dont les intervalles EATING -> DONE se chevauchent ont donc partagé une fourchette.
// (Tous les services tournent dans le même processus, les horodatages viennent de la même horloge.)
final class Meals {

    record Meal(int philosopher, Instant start, Instant end) {
        boolean overlaps(Meal other) {
            return start.isBefore(other.end) && other.start.isBefore(end);
        }
    }

    private Meals() {
    }

    static List<Meal> of(Map<Integer, List<Event>> histories) {
        List<Meal> meals = new ArrayList<>();
        histories.forEach((id, events) -> {
            Instant start = null;
            for (Event e : events) {            // déjà triés par clock
                if (e.type() == EventType.EATING) {
                    start = e.timestamp();
                } else if (e.type() == EventType.DONE && start != null) {
                    meals.add(new Meal(id, start, e.timestamp()));
                    start = null;
                }
            }
        });
        return meals;
    }

    static int count(List<Meal> meals, int philosopher) {
        return (int) meals.stream().filter(m -> m.philosopher() == philosopher).count();
    }

    // Nombre de paires de repas de voisins (qui partagent une fourchette) qui se chevauchent.
    static int neighbourOverlaps(List<Meal> meals, int n) {
        int overlaps = 0;
        for (Meal a : meals) {
            for (Meal b : meals) {
                if (a.philosopher() < b.philosopher() && shareAFork(a.philosopher(), b.philosopher(), n) && a.overlaps(b)) {
                    overlaps++;
                }
            }
        }
        return overlaps;
    }

    static boolean shareAFork(int i, int j, int n) {
        return (i + 1) % n == j || (j + 1) % n == i;
    }
}
