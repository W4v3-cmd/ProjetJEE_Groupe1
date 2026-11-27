package com.projetjee.philosopher.token;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

// Réseau simulé pour tester le protocole sans HTTP : délais aléatoires, messages perdus,
// confirmations perdues (donc jetons renvoyés en double) et philosophes coupés du réseau.
class InMemoryNetwork {

    final Map<Integer, TokenNode> nodes = new ConcurrentHashMap<>();
    final Set<Integer> down = ConcurrentHashMap.newKeySet();
    volatile double lostMessageRate = 0;   // demandes et fins de repas perdues sans que l'expéditeur le sache
    volatile double lostAckRate = 0;       // jeton bien livré, mais l'expéditeur croit à un échec et le renvoie

    Transport transportFor(int from) {
        return new Transport() {
            @Override
            public boolean sendRequest(int to, TokenRequest request) {
                return deliverMessage(from, to, () -> nodes.get(to).onRequest(request));
            }

            @Override
            public boolean sendRelease(int to, TokenRelease release) {
                return deliverMessage(from, to, () -> nodes.get(to).onRelease(release));
            }

            @Override
            public boolean sendToken(int to, TokenTransfer transfer) {
                if (unreachable(from, to)) {
                    return false;
                }
                randomDelay();
                nodes.get(to).onToken(transfer);
                return random() >= lostAckRate;
            }
        };
    }

    private boolean deliverMessage(int from, int to, Runnable delivery) {
        if (unreachable(from, to)) {
            return false;
        }
        randomDelay();
        if (random() >= lostMessageRate) {
            delivery.run();
        }
        return true;
    }

    private boolean unreachable(int from, int to) {
        return down.contains(from) || down.contains(to);
    }

    private static double random() {
        return ThreadLocalRandom.current().nextDouble();
    }

    private static void randomDelay() {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(0, 3));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
