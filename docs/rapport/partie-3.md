# Partie 3 : section critique, verrou et protocole distribué

## 3.1 Sans verrou

Pour supprimer l'interblocage de la partie 2, le philosophe demande maintenant ses deux fourchettes en une seule requête : `POST /forks/pair/acquire?left=..&right=..&philosopherId=..`. Le superviseur les donne toutes les deux ou aucune (`ForkTable.acquireBoth`). Un philosophe ne garde donc jamais une fourchette en attendant l'autre, et l'attente circulaire disparaît.

Côté philosophe, c'est la classe `PairForks` (mode `pair`).

Le serveur web traite plusieurs requêtes en même temps, avec un thread par requête. Sans verrou, « vérifier que F_i et F_i+1 sont libres » et « les réserver » ne sont pas atomiques. Le test `naive_pairRequestStillRaces` lance en même temps P0 (F0, F1) et P1 (F1, F2) : sur 100 essais, F1 est donnée aux deux plusieurs fois.

## 3.2 Avec verrou

`LockedForkTable` (activée par `supervisor.locking=true`) entoure chaque opération qui lit puis modifie l'état d'un `ReentrantLock`. Vérifier les deux fourchettes et les réserver devient une section critique : un seul thread à la fois peut l'exécuter. On en a profité pour refuser (`403`) qu'un philosophe rende une fourchette qu'il ne tient pas.

On a choisi un verrou global plutôt qu'un verrou par fourchette. Avec un verrou par fourchette, il faudrait prendre deux verrous pour une paire, et donc toujours les prendre dans le même ordre (par exemple, le plus petit numéro d'abord) pour ne pas recréer un interblocage entre threads. Le verrou global est plus simple, et les sections critiques sont très courtes (quelques lectures et écritures dans un tableau), donc il ne ralentit pas le superviseur de façon visible.

Résultats (`LockedForkTableTest`) :

| Scénario | Sans verrou | Avec verrou |
|---|---|---|
| même fourchette demandée par 2 threads, 100 essais | doubles attributions | aucune |
| F1 demandée par P0 et P1 en paires, 100 essais | doubles attributions | aucune |
| P3 rend la fourchette de P0 | accepté (`200`) | refusé (`403`) |
| 5 philosophes × 200 repas en paires | | aucun interblocage, aucune fourchette partagée |

En vrai, avec `./run.sh 5 pair-locked --philosopher.min-duration-ms=0 --philosopher.max-duration-ms=20`, chaque philosophe a mangé entre 244 et 296 fois en 30 s. Le superviseur a accordé 1 329 paires et en a refusé 625 (fourchette déjà prise, le philosophe réessaie 100 ms plus tard).

Il reste deux limites. Le superviseur est un point unique de défaillance : s'il tombe, plus personne ne mange. Et rien ne garantit l'équité : un philosophe peut perdre la course à chaque nouvel essai.

## 3.3 Protocole distribué par jetons

La conception complète (règle d'attribution, messages, horloges de Lamport, arguments de sûreté, d'absence d'interblocage et de famine, exemple déroulé à 3 philosophes) est dans [`docs/conception-jetons.md`](../conception-jetons.md).

En résumé : chaque fourchette a un jeton. Un philosophe affamé diffuse une demande horodatée avec une horloge de Lamport, et un jeton va toujours à la plus ancienne demande qui en a besoin. On ne mange qu'avec ses deux jetons, et on ne cède rien pendant un repas.

### Implémentation

| Classe | Rôle |
|---|---|
| `TokenNode` | état et règles du protocole : horloge, jetons, file des demandes, renvois |
| `TokenRequest`, `TokenRelease`, `TokenTransfer` | les trois messages |
| `Transport` / `HttpTransport` | envoi des messages ; en HTTP vers les routes `/token/*` |
| `TokenController` | reçoit les messages des autres philosophes |
| `TokenForks` | branche le protocole dans `Philosopher` (mode `token`) |

`TokenNode` est appelé en même temps par le thread du philosophe et par les threads HTTP qui reçoivent les messages. Tout son état est protégé par `synchronized`, et les envois partent sur un autre thread (`outbox`) : on ne fait jamais d'appel réseau en tenant le verrou, sinon deux philosophes qui s'écrivent en même temps pourraient se bloquer mutuellement.

### Deux problèmes trouvés grâce aux tests

1. Une fin de repas perdue laissait une demande périmée dans la file des autres. Ils envoyaient alors leurs jetons à un philosophe qui n'en avait plus besoin. Correction : quand on reçoit un jeton inutile, on renvoie sa dernière fin de repas à l'expéditeur.
2. Tempête de messages. Au début, un philosophe en attente rediffusait sa demande à chaque réveil. Or il est réveillé à chaque message reçu, et chaque rediffusion réveille les autres. On mesurait environ 1 600 envois par seconde et par philosophe, et les jetons restaient bloqués derrière dans la file d'envoi : chaque philosophe mangeait une fois, puis plus rien. La sûreté tenait (aucune fourchette partagée), mais pas la vivacité. Correction : on ne rediffuse qu'une fois le délai de renvoi réellement écoulé. Après la correction, on passe de 1 repas à environ 120 repas par philosophe en 3 s.

### Résultats des tests

Les tests utilisent un réseau simulé en mémoire (`InMemoryNetwork`), qui peut ajouter des délais, perdre des messages, dupliquer des jetons ou couper un philosophe du réseau. Pendant chaque repas, on compte combien de philosophes utilisent chaque fourchette : au-delà de 1, c'est une violation.

| Test | Situation | Résultat |
|---|---|---|
| `TokenNodeTest` (11 tests, Mockito) | règles une par une : jeton cédé à plus ancien, gardé face à plus récent, rien pendant un repas, doublon ignoré, vieille demande ignorée, horloge de Lamport, renvoi en cas d'échec | tous passent |
| `fivePhilosophers_mutualExclusion_noDeadlock_fairness` | 5 philosophes affamés en boucle pendant 3 s | 121 à 123 repas chacun, 0 violation |
| `twoPhilosophersSharingBothForks` | 2 philosophes qui veulent les mêmes 2 fourchettes | 0 violation |
| `tenPhilosophers` | 10 philosophes | 0 violation, tout le monde mange |
| `lostMessagesAndDuplicatedTokens` | 30 % de demandes et fins de repas perdues, 30 % de jetons livrés en double | 88 à 104 repas chacun en 4 s, 0 violation |
| `philosopherCutOffThenBack` | P2 coupé du réseau pendant 800 ms | blocage partiel pendant la coupure, puis tout le monde remange (environ 20 repas avant, plus de 100 après), 0 violation |

### En vrai

```bash
./run.sh 5 token --philosopher.min-duration-ms=0 --philosopher.max-duration-ms=50
```

Sur 30 s, chaque philosophe a mangé entre 168 et 174 fois. On a fusionné et trié par heure les événements `EATING` et `DONE` des 5 logs (1 738 événements) : il n'y a jamais eu deux voisins en train de manger en même temps. `GET /token/state` montre l'état d'un philosophe à un instant donné, par exemple pour P0 :

```json
{"clock":6345, "eating":false, "heldForks":[],
 "pendingRequests":[{"philosopherId":3,"timestamp":6315,...},{"philosopherId":4,"timestamp":6329,...},
                    {"philosopherId":1,"timestamp":6331,...},{"philosopherId":0,"timestamp":6342,...},
                    {"philosopherId":2,"timestamp":6344,...}]}
```

La file est bien triée par horodatage : P0 attend derrière P3, P4 et P1, qui ont demandé avant lui.

### Limites

- Un philosophe qui tombe en panne en tenant des jetons bloque ses voisins jusqu'à son retour. Le test de coupure le montre : rien n'est perdu ni dupliqué, mais il faut attendre. Pour régénérer un jeton, il faudrait détecter la panne et se mettre d'accord entre survivants.
- Chaque demande coûte 2 × (N − 1) messages (demande et fin de repas), plus les renvois. Ça convient pour quelques philosophes, pas pour des centaines.

## 3.4 Comparaison avec ZooKeeper

### Implémentation

On a refait la même chose avec Apache ZooKeeper et la bibliothèque Curator. Chaque fourchette est un verrou distribué : la recette `InterProcessMutex`, sur le chemin `/philosophes/fourchettes/<numéro>`. Tout tient dans `ZooKeeperForks` (mode `zookeeper`), une soixantaine de lignes.

Pour éviter l'interblocage, tout le monde prend ses deux verrous dans le même ordre : le plus petit numéro d'abord. P4, qui utilise F4 et F0, prend donc F0 puis F4. Il ne peut plus y avoir d'attente circulaire, puisque toutes les attentes vont dans le sens des numéros croissants.

Pour lancer sans Docker, le module `zookeeper-dev` démarre un serveur ZooKeeper local (`./run.sh 5 zookeeper`). Les tests utilisent un serveur embarqué (`TestingServer` de Curator).

### Résultats

| Mesure | Jetons (3.3) | ZooKeeper (3.4) |
|---|---|---|
| Test 3 s, penser 0-2 ms, manger 1-3 ms (`fivePhilosophers...`) | 123 à 125 repas par philosophe | 29 à 60 repas par philosophe |
| En vrai 30 s, durées 0-50 ms | 168 à 174 repas | 132 à 166 repas |
| Exclusion mutuelle (tests et traces) | 0 violation | 0 violation |
| Panne d'un philosophe qui tient des fourchettes | ses voisins attendent son retour | ses verrous disparaissent avec sa session, les autres continuent (`crashedPhilosopherReleasesItsForksAutomatically`) |

### Comparaison

| Critère | Jetons (notre protocole) | ZooKeeper |
|---|---|---|
| Architecture | totalement distribuée, aucun service central | un serveur ZooKeeper (en production, un ensemble de 3 ou 5 serveurs) |
| Prévention de l'interblocage | priorité à la demande la plus ancienne (horloges de Lamport) | ordre global sur les fourchettes |
| Équité | premier arrivé, premier servi pour toute la table | file d'attente équitable par verrou, mais l'ordre global défavorise P0 et P4, qui se disputent F0 en premier (29-30 repas contre 51-60 dans le test) |
| Messages par repas | demande et fin de repas diffusées (2 × (N − 1)), plus les transferts de jetons | par verrou : créer un nœud séquentiel, lister la file, le supprimer, plus les notifications ; tout passe par le serveur |
| Panne d'un philosophe | jetons bloqués jusqu'à son retour | nœuds éphémères supprimés à l'expiration de la session : libération automatique |
| Panne de l'infrastructure | pas de point central | si ZooKeeper (ou sa majorité) tombe, plus personne ne mange |
| Complexité du code | environ 250 lignes très délicates (`TokenNode`), deux bugs de vivacité trouvés par les tests | environ 60 lignes (`ZooKeeperForks`), la difficulté est cachée dans ZooKeeper |
| Dépendances | aucune | un serveur ZooKeeper à déployer et surveiller |

Notre protocole par jetons a un meilleur débit et une meilleure équité ici, et il ne dépend d'aucun service central. Mais il a été long à mettre au point, et il ne sait pas récupérer les jetons d'un philosophe en panne. ZooKeeper donne une solution correcte en quelques lignes, qui résiste à la panne d'un philosophe. En échange, il ajoute un service à exploiter, qui devient lui-même le point critique, et chaque prise de verrou est un aller-retour vers ce serveur. Pour un vrai projet, on choisirait ZooKeeper (ou un outil équivalent) plutôt que d'écrire et de prouver son propre protocole.
