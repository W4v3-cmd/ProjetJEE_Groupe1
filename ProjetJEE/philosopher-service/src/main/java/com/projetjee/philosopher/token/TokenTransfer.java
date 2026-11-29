package com.projetjee.philosopher.token;

// Envoie le jeton de la fourchette forkId. seq augmente à chaque transfert :
// le destinataire ignore un jeton dont il a déjà vu le numéro (copie renvoyée après une réponse perdue).
public record TokenTransfer(int forkId, long seq, int from, long clock) {
}
