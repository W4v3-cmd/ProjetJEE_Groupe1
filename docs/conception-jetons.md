# Conception du protocole par jetons (partie 3.3)

Ce document décrit le protocole avant le code. Il répond aux questions de l'énoncé : attribution des fourchettes, messages, gestion des demandes simultanées, pertes de messages, exclusion mutuelle, interblocage et famine.

## Principe

Il n'y a plus de superviseur. Chaque fourchette `Fk` a un jeton unique : celui qui a le jeton a le droit d'utiliser la fourchette. Au départ, le philosophe `Pk` a le jeton de `Fk`. Les jetons se déplacent ensuite d'un philosophe à l'autre par HTTP.

Un philosophe ne mange que lorsqu'il a les deux jetons de ses fourchettes. Tant qu'il mange, il ne donne aucun de ses jetons.

## Règle d'attribution des fourchettes

Le philosophe `Pi` demande les fourchettes `Fi` et `F(i+1) mod N`. Le protocole ne dépend pas de ce choix : une demande contient les numéros des deux fourchettes voulues, donc n'importe quelle paire marcherait. On garde la règle de la table ronde pour pouvoir comparer avec les parties 2 et 3.2.

## Horloge de Lamport

Chaque philosophe a une horloge logique `clock` :

- avant d'envoyer un message ou de faire une demande : `clock = clock + 1` ;
- à la réception d'un message qui porte une horloge `h` : `clock = max(clock, h) + 1`.

Une demande porte l'horloge de son émetteur au moment où il la fait. On compare deux demandes par `(horodatage, id du philosophe)`. L'id départage deux demandes de même horodatage, ce qui donne un ordre total : deux demandes ne sont jamais à égalité.

## Messages

| Message | Route | Champs | Rôle |
|---|---|---|---|
| Demande | `POST /token/request` | `philosopherId`, `timestamp`, `firstFork`, `secondFork` | diffusée à tous : « je veux ces deux fourchettes » |
| Fin de repas | `POST /token/release` | `philosopherId`, `requestTimestamp`, `clock` | diffusée à tous : « ma demande est servie, oubliez-la » |
| Jeton | `POST /token/transfer` | `forkId`, `seq`, `from`, `clock` | envoyé à un seul philosophe : « voici le jeton de cette fourchette » |

## Ce que chaque philosophe mémorise

- les jetons qu'il a en ce moment, avec leur numéro de séquence ;
- une file des demandes reçues (y compris la sienne), triée par `(horodatage, id)` ;
- pour chaque philosophe, l'horodatage de sa dernière demande servie, pour ignorer une vieille demande qui arriverait en retard ;
- pour chaque fourchette, le plus grand numéro de séquence de jeton vu, pour ignorer un jeton reçu deux fois.

## Règle de transfert d'un jeton

À chaque changement (demande reçue, jeton reçu, fin de repas), un philosophe qui ne mange pas regarde chacun de ses jetons :

1. il cherche, dans sa file, la plus ancienne demande qui a besoin de cette fourchette ;
2. si cette demande est la sienne, ou s'il n'y en a pas, il garde le jeton ;
3. sinon, il envoie le jeton à l'auteur de cette demande, avec un numéro de séquence augmenté de 1.

En résumé : un jeton va toujours à la demande la plus ancienne qui en a besoin, même si son détenteur a lui aussi faim avec une demande plus récente.

## Demandes simultanées

Deux philosophes qui demandent en même temps ont des horodatages différents, ou le même horodatage et des id différents. Tous les philosophes classent ces deux demandes dans le même ordre. Le détenteur d'un jeton convoité le donne donc au même gagnant, quelle que soit l'ordre d'arrivée des messages.

## Messages perdus, délais et retransmission

- Une demande ou une fin de repas qui ne passe pas est renvoyée plusieurs fois, avec un délai entre deux essais.
- Un philosophe qui attend ses jetons rediffuse sa demande à intervalles réguliers. Le destinataire reconnaît une demande déjà connue (même horodatage, même id) et ne la compte qu'une fois.
- Si une fin de repas se perd, les autres gardent une demande périmée dans leur file et peuvent envoyer un jeton à quelqu'un qui n'en a plus besoin. Celui-ci le transmet à la demande suivante, et renvoie sa dernière fin de repas à l'expéditeur pour qu'il nettoie sa file.
- Un jeton est renvoyé jusqu'à ce que le destinataire confirme l'avoir reçu. Si la confirmation se perd alors que le jeton est arrivé, le destinataire le reçoit deux fois. Il ignore la seconde copie grâce au numéro de séquence, donc le jeton n'est jamais dupliqué.
- Les appels HTTP ont un délai maximum (1 s pour la connexion, 2 s pour la réponse) : un pair lent ne bloque pas les autres.

## Pourquoi une fourchette n'est jamais utilisée par deux philosophes

Un jeton est retiré de l'état de son détenteur avant d'être envoyé. Le destinataire l'accepte seulement si son numéro de séquence est plus grand que le dernier qu'il a vu. À tout moment, un jeton est donc chez au plus un philosophe, ou en route. Comme il faut tenir le jeton pour manger, et qu'on ne le donne jamais pendant un repas, deux philosophes ne peuvent pas utiliser la même fourchette en même temps.

## Pourquoi il n'y a pas d'interblocage

Prenons la demande `R` la plus ancienne parmi celles qui ne sont pas encore servies. Pour chaque fourchette dont `R` a besoin :

- si le détenteur du jeton mange, il finira son repas (durée finie) puis appliquera la règle de transfert ;
- s'il ne mange pas, `R` est la plus ancienne demande qui veut ce jeton, donc il le lui envoie dès qu'il connaît `R` (la retransmission garantit qu'il finira par la recevoir).

`R` finit donc par obtenir ses deux jetons. Il ne peut pas y avoir de cycle d'attente, parce que tout le monde cède devant la demande la plus ancienne : personne ne garde un jeton en attendant un autre jeton tenu par une demande plus ancienne.

## Pourquoi il n'y a pas de famine

Une nouvelle demande reçoit un horodatage plus grand que toutes les demandes que son auteur connaît déjà. Une demande en attente ne peut donc être doublée que par un nombre fini de demandes plus anciennes. Après chaque repas servi, elle se rapproche de la tête de la file, et elle finit par être la plus ancienne. D'après le paragraphe précédent, elle est alors servie. C'est un ordre « premier arrivé, premier servi » au sens des horloges de Lamport, ce qui assure l'équité.

## Exemple déroulé à 3 philosophes

N = 3. P0 veut F0 et F1, P1 veut F1 et F2, P2 veut F2 et F0. Au départ, P0 a J0, P1 a J1 et P2 a J2, et toutes les horloges valent 0. Les trois ont faim en même temps.

1. Chacun fait sa demande avec l'horloge 1 : `R0 = (1, P0)`, `R1 = (1, P1)`, `R2 = (1, P2)`. L'ordre est `R0 < R1 < R2` (même horodatage, l'id départage).
2. P1 reçoit `R0`, qui veut F1 et est plus ancienne que `R1` : P1 envoie J1 à P0.
3. P2 reçoit `R0`, qui veut F0, mais P2 n'a pas J0. Pour J2, la plus ancienne demande qui le veut est `R1` : P2 envoie J2 à P1.
4. P0 a maintenant J0 et J1 : il mange. Pendant ce temps, P1 a J2 mais attend J1, et P2 attend tout.
5. P0 finit, diffuse sa fin de repas, et tout le monde retire `R0`. J0 est voulu par `R2`, donc P0 l'envoie à P2. J1 est voulu par `R1`, donc P0 l'envoie à P1.
6. P1 a J1 et J2 : il mange. P2 a J0 et attend J2.
7. P1 finit et envoie J2 à P2, qui mange enfin.

Chaque philosophe a mangé une fois, dans l'ordre de ses demandes, et aucune fourchette n'a jamais été chez deux philosophes à la fois.

## Limites

- Si un philosophe tombe en panne pendant qu'il a des jetons, ses fourchettes sont bloquées jusqu'à son retour. Pour régénérer un jeton perdu, il faudrait un détecteur de pannes et un accord entre les survivants, ce qui dépasse le cadre du projet. ZooKeeper (partie 3.4) règle ce cas grâce à ses sessions qui expirent.
- Chaque demande est diffusée à tout le monde : N − 1 messages par demande, plus N − 1 pour la fin de repas. C'est acceptable pour quelques philosophes, mais ça ne passe pas à grande échelle.
