package com.projetjee.philosopher.token;

// Envoie un message à un autre philosophe. Renvoie true si le destinataire a confirmé la réception.
// En HTTP c'est HttpTransport ; les tests utilisent un réseau simulé en mémoire.
public interface Transport {

    boolean sendRequest(int to, TokenRequest request);

    boolean sendRelease(int to, TokenRelease release);

    boolean sendToken(int to, TokenTransfer transfer);
}
