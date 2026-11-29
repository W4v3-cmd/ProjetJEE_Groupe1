package com.projetjee.philosopher.token;

import java.util.Comparator;

// Demande diffusée à tous : "le philosophe philosopherId veut ces deux fourchettes".
// timestamp est l'horloge de Lamport de l'émetteur au moment de la demande.
public record TokenRequest(int philosopherId, long timestamp, int firstFork, int secondFork) {

    // La plus ancienne demande passe en premier. À horodatage égal, le plus petit id gagne (ordre total).
    public static final Comparator<TokenRequest> PRIORITY =
            Comparator.comparingLong(TokenRequest::timestamp).thenComparingInt(TokenRequest::philosopherId);

    public boolean needs(int forkId) {
        return firstFork == forkId || secondFork == forkId;
    }
}
