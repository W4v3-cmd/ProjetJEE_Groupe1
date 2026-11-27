package com.projetjee.philosopher;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

// Partie 3.4 : chaque fourchette est un verrou distribué ZooKeeper (recette InterProcessMutex de Curator).
// Pour éviter l'interblocage, tout le monde prend ses deux verrous dans le même ordre : le plus petit numéro d'abord.
// P4 (fourchettes 4 et 0) prend donc F0 puis F4, ce qui casse l'attente circulaire.
public class ZooKeeperForks implements Forks {

    static final String FORKS_PATH = "/philosophes/fourchettes/";

    private final InterProcessMutex first;
    private final InterProcessMutex second;

    public ZooKeeperForks(CuratorFramework client, int left, int right) {
        first = new InterProcessMutex(client, FORKS_PATH + Math.min(left, right));
        second = new InterProcessMutex(client, FORKS_PATH + Math.max(left, right));
    }

    @Override
    public void take() throws InterruptedException {
        lock(first);
        try {
            lock(second);
        } catch (RuntimeException | InterruptedException e) {
            unlock(first);   // on ne garde pas la première fourchette si la seconde échoue
            throw e;
        }
    }

    @Override
    public void putDown() {
        unlock(second);
        unlock(first);
    }

    private static void lock(InterProcessMutex mutex) throws InterruptedException {
        try {
            mutex.acquire();
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("ZooKeeper injoignable", e);
        }
    }

    private static void unlock(InterProcessMutex mutex) {
        try {
            if (mutex.isAcquiredInThisProcess()) {
                mutex.release();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de rendre la fourchette", e);
        }
    }
}
