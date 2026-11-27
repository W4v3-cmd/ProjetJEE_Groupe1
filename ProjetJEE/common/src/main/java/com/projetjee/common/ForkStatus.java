package com.projetjee.common;

// État d'une fourchette tel que le renvoie le supervisor-service. holder vaut null si la fourchette est libre.
public record ForkStatus(int forkId, boolean available, Integer holder) {
}
