package com.projetjee.common;

import java.time.Instant;

/**
 * Événement envoyé par un philosophe au moniteur (POST /events).
 *
 * @param philosopherId identifiant du philosophe émetteur
 * @param type          type d'événement (HUNGRY, EATING, DONE)
 * @param clock         valeur de l'horloge logique locale du philosophe au moment de l'événement
 * @param timestamp     heure réelle d'émission, utilisée uniquement pour l'affichage
 */
public record Event(int philosopherId, EventType type, long clock, Instant timestamp) {
}
