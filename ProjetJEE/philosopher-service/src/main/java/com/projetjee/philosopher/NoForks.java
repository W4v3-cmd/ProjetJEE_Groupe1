package com.projetjee.philosopher;

// Partie 1 (philosophes gâtés) : aucune ressource partagée, il n'y a rien à prendre ni à rendre.
public class NoForks implements Forks {

    @Override
    public void take() {
    }

    @Override
    public void putDown() {
    }
}
