package com.projetjee.philosopher;

// Parties 3.1 et 3.2 : le philosophe demande ses deux fourchettes en une seule requête.
// Le superviseur les donne toutes les deux ou aucune : on ne garde jamais une fourchette en attendant l'autre.
// Selon supervisor.locking, cette réservation est protégée par un verrou (3.2) ou non (3.1).
public class PairForks implements Forks {

    private final int id;
    private final int left;
    private final int right;
    private final SupervisorClient supervisor;
    private final long retryDelayMs;

    public PairForks(int id, int left, int right, SupervisorClient supervisor, long retryDelayMs) {
        this.id = id;
        this.left = left;
        this.right = right;
        this.supervisor = supervisor;
        this.retryDelayMs = retryDelayMs;
    }

    @Override
    public void take() throws InterruptedException {
        while (!supervisor.acquirePair(left, right, id)) {
            Thread.sleep(retryDelayMs);
        }
    }

    @Override
    public void putDown() {
        supervisor.releasePair(left, right, id);
    }
}
