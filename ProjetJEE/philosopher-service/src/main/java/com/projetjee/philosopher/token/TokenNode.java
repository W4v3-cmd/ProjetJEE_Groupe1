package com.projetjee.philosopher.token;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

// Partie 3.3 : la partie "protocole" d'un philosophe. Conception détaillée : docs/conception-jetons.md
//
// Deux sortes de threads appellent ce code en même temps :
//  - le thread du philosophe (acquire / release) ;
//  - les threads HTTP qui reçoivent les messages des autres (onRequest / onRelease / onToken).
// Tout l'état est donc protégé par le moniteur de l'objet (synchronized). Les envois partent
// sur un autre thread (outbox) pour ne jamais faire un appel réseau en tenant le verrou.
public class TokenNode implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TokenNode.class);
    private static final int MESSAGE_ATTEMPTS = 10;

    private final int id;
    private final List<Integer> peers;
    private final Transport transport;
    private final ScheduledExecutorService outbox;
    private final long resendDelayMs;

    private long clock = 0;                                                    // horloge de Lamport
    private final Map<Integer, Long> tokens = new HashMap<>();                 // jetons détenus -> numéro de séquence
    private final Map<Integer, Long> lastSeq = new HashMap<>();                // plus grand numéro vu par fourchette
    private final TreeSet<TokenRequest> queue = new TreeSet<>(TokenRequest.PRIORITY);
    private final Map<Integer, Long> servedUpTo = new HashMap<>();             // dernière demande servie par philosophe
    private TokenRequest myRequest;
    private TokenRelease lastRelease;                                          // dernière fin de repas diffusée
    private boolean eating;

    public TokenNode(int id, int ownFork, List<Integer> peers, Transport transport,
                     ScheduledExecutorService outbox, long resendDelayMs) {
        this.id = id;
        this.peers = List.copyOf(peers);
        this.transport = transport;
        this.outbox = outbox;
        this.resendDelayMs = resendDelayMs;
        tokens.put(ownFork, 0L);   // au départ, Pk a le jeton de Fk
        lastSeq.put(ownFork, 0L);
    }

    // ---------- Côté philosophe ----------

    // Bloque jusqu'à avoir les jetons des deux fourchettes. Rediffuse la demande tant qu'elle n'est pas servie.
    public void acquire(int firstFork, int secondFork) throws InterruptedException {
        TokenRequest request;
        synchronized (this) {
            clock++;
            request = new TokenRequest(id, clock, firstFork, secondFork);
            myRequest = request;
            queue.add(request);
            dispatch();
        }
        broadcastRequest(request);

        long nextResend = System.currentTimeMillis() + resendDelayMs;
        while (true) {
            synchronized (this) {
                // On est réveillé à chaque message reçu : on revérifie, et on se rendort jusqu'à la date de renvoi.
                // (Rediffuser à chaque réveil provoquait une tempête de messages qui bloquait l'envoi des jetons.)
                while (!tryStartEating(request)) {
                    long remaining = nextResend - System.currentTimeMillis();
                    if (remaining <= 0) {
                        break;
                    }
                    wait(remaining);
                }
                if (eating) {
                    return;
                }
            }
            broadcastRequest(request);   // toujours en attente après le délai : on renvoie la demande, elle s'est peut-être perdue
            nextResend = System.currentTimeMillis() + resendDelayMs;
        }
    }

    // Fin du repas : on oublie sa demande, on prévient tout le monde, et on donne les jetons demandés.
    public void release() {
        TokenRelease release;
        synchronized (this) {
            if (myRequest == null) {
                return;
            }
            eating = false;
            queue.remove(myRequest);
            servedUpTo.merge(id, myRequest.timestamp(), Math::max);
            clock++;
            release = new TokenRelease(id, myRequest.timestamp(), clock);
            lastRelease = release;
            myRequest = null;
            dispatch();
        }
        for (int peer : peers) {
            send(() -> transport.sendRelease(peer, release), MESSAGE_ATTEMPTS);
        }
    }

    // ---------- Messages reçus ----------

    public synchronized void onRequest(TokenRequest request) {
        receiveClock(request.timestamp());
        int author = request.philosopherId();
        if (request.timestamp() <= servedUpTo.getOrDefault(author, -1L)) {
            return;   // vieille demande déjà servie, arrivée en retard
        }
        boolean newerAlreadyKnown = queue.stream()
                .anyMatch(q -> q.philosopherId() == author && q.timestamp() > request.timestamp());
        if (newerAlreadyKnown) {
            return;
        }
        queue.removeIf(q -> q.philosopherId() == author && q.timestamp() < request.timestamp());
        queue.add(request);   // une demande déjà connue (renvoi) n'est pas ajoutée deux fois
        dispatch();
    }

    public synchronized void onRelease(TokenRelease release) {
        receiveClock(release.clock());
        servedUpTo.merge(release.philosopherId(), release.requestTimestamp(), Math::max);
        queue.removeIf(q -> q.philosopherId() == release.philosopherId()
                && q.timestamp() <= release.requestTimestamp());
        dispatch();
    }

    public synchronized void onToken(TokenTransfer transfer) {
        receiveClock(transfer.clock());
        if (transfer.seq() <= lastSeq.getOrDefault(transfer.forkId(), -1L)) {
            return;   // copie d'un jeton déjà reçu : on l'ignore, sinon il existerait deux fois
        }
        lastSeq.put(transfer.forkId(), transfer.seq());
        tokens.put(transfer.forkId(), transfer.seq());
        log.debug("P{} reçoit le jeton de F{} (seq={}) de P{}", id, transfer.forkId(), transfer.seq(), transfer.from());
        boolean unwanted = myRequest == null || !myRequest.needs(transfer.forkId());
        if (unwanted && lastRelease != null) {
            // On nous envoie un jeton dont on n'a pas besoin : l'expéditeur a sans doute raté notre fin de repas.
            TokenRelease repeat = lastRelease;
            send(() -> transport.sendRelease(transfer.from(), repeat), MESSAGE_ATTEMPTS);
        }
        dispatch();
    }

    // ---------- Règle de transfert (appelée avec le verrou) ----------

    // Chaque jeton va à la plus ancienne demande qui en a besoin. On ne donne rien pendant un repas.
    private void dispatch() {
        if (!eating) {
            for (int fork : new ArrayList<>(tokens.keySet())) {
                TokenRequest oldest = oldestRequestNeeding(fork);
                if (oldest == null || oldest.philosopherId() == id) {
                    continue;   // personne ne le veut, ou c'est notre demande la plus ancienne : on le garde
                }
                long seq = tokens.remove(fork) + 1;
                lastSeq.put(fork, seq);
                clock++;
                TokenTransfer transfer = new TokenTransfer(fork, seq, id, clock);
                int to = oldest.philosopherId();
                log.debug("P{} envoie le jeton de F{} à P{} (seq={})", id, fork, to, seq);
                send(() -> transport.sendToken(to, transfer), Integer.MAX_VALUE);   // un jeton ne doit jamais se perdre
            }
        }
        notifyAll();
    }

    private TokenRequest oldestRequestNeeding(int fork) {
        for (TokenRequest request : queue) {
            if (request.needs(fork)) {
                return request;
            }
        }
        return null;
    }

    private boolean tryStartEating(TokenRequest request) {
        if (tokens.containsKey(request.firstFork()) && tokens.containsKey(request.secondFork())) {
            eating = true;
            return true;
        }
        return false;
    }

    private void receiveClock(long received) {
        clock = Math.max(clock, received) + 1;
    }

    // ---------- Envois ----------

    private void broadcastRequest(TokenRequest request) {
        for (int peer : peers) {
            send(() -> transport.sendRequest(peer, request), MESSAGE_ATTEMPTS);
        }
    }

    // Envoie sur le thread de l'outbox et réessaie après resendDelayMs tant que ça échoue.
    private void send(BooleanSupplier message, int attempts) {
        if (!outbox.isShutdown()) {
            outbox.execute(() -> attempt(message, attempts));
        }
    }

    private void attempt(BooleanSupplier message, int attemptsLeft) {
        if (outbox.isShutdown() || message.getAsBoolean()) {
            return;
        }
        if (attemptsLeft > 1) {
            int next = attemptsLeft == Integer.MAX_VALUE ? attemptsLeft : attemptsLeft - 1;
            outbox.schedule(() -> attempt(message, next), resendDelayMs, TimeUnit.MILLISECONDS);
        } else {
            log.warn("P{} : message abandonné après plusieurs essais", id);
        }
    }

    @Override
    public void close() {
        outbox.shutdownNow();
    }

    // ---------- Pour les tests et GET /token/state ----------

    public synchronized long clock() {
        return clock;
    }

    public synchronized List<Integer> heldForks() {
        return new ArrayList<>(tokens.keySet());
    }

    public synchronized List<TokenRequest> pendingRequests() {
        return new ArrayList<>(queue);
    }

    public synchronized boolean isEating() {
        return eating;
    }
}
