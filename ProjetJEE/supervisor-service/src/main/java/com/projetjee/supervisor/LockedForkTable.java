package com.projetjee.supervisor;

import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

// Partie 3.2 : toute opération qui lit puis modifie l'état des fourchettes est une section critique.
// Un seul thread à la fois peut y entrer, grâce au verrou.
public class LockedForkTable extends ForkTable {

    private final ReentrantLock lock = new ReentrantLock();

    public LockedForkTable(int count) {
        super(count);
    }

    @Override
    public boolean isAvailable(int forkId) {
        lock.lock();
        try {
            return super.isAvailable(forkId);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Integer holder(int forkId) {
        lock.lock();
        try {
            return super.holder(forkId);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean acquire(int forkId, int philosopherId) {
        lock.lock();
        try {
            return super.acquire(forkId, philosopherId);
        } finally {
            lock.unlock();
        }
    }

    // Vérifier F_i et F_i+1, puis réserver les deux ou refuser : tout se passe sous le même verrou.
    @Override
    public boolean acquireBoth(int left, int right, int philosopherId) {
        lock.lock();
        try {
            return super.acquireBoth(left, right, philosopherId);
        } finally {
            lock.unlock();
        }
    }

    // Seul le détenteur peut rendre sa fourchette (corrige la faille de la partie 2).
    @Override
    public boolean release(int forkId, int philosopherId) {
        check(forkId);
        lock.lock();
        try {
            if (!Objects.equals(holders[forkId], philosopherId)) {
                return false;
            }
            holders[forkId] = null;
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean releaseBoth(int left, int right, int philosopherId) {
        check(left);
        check(right);
        lock.lock();
        try {
            if (!Objects.equals(holders[left], philosopherId) || !Objects.equals(holders[right], philosopherId)) {
                return false;
            }
            holders[left] = null;
            holders[right] = null;
            return true;
        } finally {
            lock.unlock();
        }
    }
}
