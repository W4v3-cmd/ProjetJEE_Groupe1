package com.projetjee.philosopher;

// Comment un philosophe obtient et rend ses deux fourchettes.
// Chaque partie de l'énoncé en fournit une version : le philosophe, lui, ne change pas.
public interface Forks {

    // Bloque jusqu'à ce que le philosophe tienne ses deux fourchettes.
    void take() throws InterruptedException;

    // Rend les deux fourchettes.
    void putDown();
}
