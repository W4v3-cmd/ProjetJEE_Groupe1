package com.projetjee.common;

/**
 * Types d'événements qu'un philosophe envoie au moniteur.
 */
public enum EventType {
    /** Le philosophe a fini de penser et veut manger. */
    HUNGRY,
    /** Le philosophe commence à manger. */
    EATING,
    /** Le philosophe a fini de manger et retourne penser. */
    DONE
}
