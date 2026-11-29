package com.projetjee.supervisor;

// Version NAÏVE (parties 2 et 3.1) : aucune synchronisation et aucun contrôle de cohérence.
// Le serveur web traite plusieurs requêtes en même temps avec des threads différents :
// les méthodes ci-dessous peuvent donc s'exécuter en parallèle sur le même tableau.
public class ForkTable {

    // holders[f] = id du philosophe qui tient la fourchette f, ou null si elle est libre
    protected final Integer[] holders;

    public ForkTable(int count) {
        holders = new Integer[count];
    }

    public int count() {
        return holders.length;
    }

    public boolean isAvailable(int forkId) {
        return holders[check(forkId)] == null;
    }

    public Integer holder(int forkId) {
        return holders[check(forkId)];
    }

    // NAÏF (volontaire) : "vérifier puis prendre" n'est pas atomique.
    // Deux threads peuvent voir la fourchette libre en même temps et la prendre tous les deux.
    public boolean acquire(int forkId, int philosopherId) {
        check(forkId);
        if (holders[forkId] == null) {
            betweenCheckAndSet();
            holders[forkId] = philosopherId;
            return true;
        }
        return false;
    }

    // NAÏF (volontaire) : on ne vérifie pas que c'est bien le détenteur qui rend la fourchette.
    public boolean release(int forkId, int philosopherId) {
        check(forkId);
        holders[forkId] = null;
        return true;
    }

    // Partie 3.1 : le philosophe demande ses deux fourchettes d'un coup, mais toujours sans verrou.
    public boolean acquireBoth(int left, int right, int philosopherId) {
        check(left);
        check(right);
        if (holders[left] == null && holders[right] == null) {
            betweenCheckAndSet();
            holders[left] = philosopherId;
            holders[right] = philosopherId;
            return true;
        }
        return false;
    }

    public boolean releaseBoth(int left, int right, int philosopherId) {
        boolean leftReleased = release(left, philosopherId);
        boolean rightReleased = release(right, philosopherId);
        return leftReleased && rightReleased;
    }

    // Ne fait rien en temps normal. Les tests la redéfinissent (sleep) pour élargir
    // la fenêtre entre la vérification et la modification, et rendre la course visible.
    protected void betweenCheckAndSet() {
    }

    protected int check(int forkId) {
        if (forkId < 0 || forkId >= holders.length) {
            throw new UnknownForkException(forkId);
        }
        return forkId;
    }
}
