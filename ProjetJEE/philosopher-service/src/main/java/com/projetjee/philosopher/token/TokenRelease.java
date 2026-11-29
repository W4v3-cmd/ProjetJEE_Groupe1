package com.projetjee.philosopher.token;

// Diffusé à tous à la fin d'un repas : "ma demande d'horodatage requestTimestamp est servie, oubliez-la".
public record TokenRelease(int philosopherId, long requestTimestamp, long clock) {
}
