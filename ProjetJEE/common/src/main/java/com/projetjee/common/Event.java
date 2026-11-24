package com.projetjee.common;

import java.time.Instant;

// clock : horloge logique locale du philosophe, sert à ordonner ses événements.
// timestamp : heure réelle, uniquement pour l'affichage.
public record Event(int philosopherId, EventType type, long clock, Instant timestamp) {
}
