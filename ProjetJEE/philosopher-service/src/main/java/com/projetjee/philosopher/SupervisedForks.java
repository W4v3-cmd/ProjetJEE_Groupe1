package com.projetjee.philosopher;

// Partie 2 : le philosophe demande ses fourchettes une par une au superviseur.
// Version NAÏVE (volontaire) : il garde la gauche pendant qu'il attend la droite, ce qui permet l'interblocage.
public class SupervisedForks implements Forks {

    private final int id;
    private final int left;
    private final int right;
    private final SupervisorClient supervisor;
    private final long retryDelayMs;

    public SupervisedForks(int id, int left, int right, SupervisorClient supervisor, long retryDelayMs) {
        this.id = id;
        this.left = left;
        this.right = right;
        this.supervisor = supervisor;
        this.retryDelayMs = retryDelayMs;
    }

    @Override
    public void take() throws InterruptedException {
        waitAndAcquire(left);
        waitAndAcquire(right);
    }

    @Override
    public void putDown() {
        supervisor.release(left, id);
        supervisor.release(right, id);
    }

    private void waitAndAcquire(int forkId) throws InterruptedException {
        while (true) {
            // "disponible ?" puis "je prends" : deux requêtes séparées, comme le décrit l'énoncé
            if (supervisor.isAvailable(forkId) && supervisor.acquire(forkId, id)) {
                return;
            }
            Thread.sleep(retryDelayMs);
        }
    }
}
