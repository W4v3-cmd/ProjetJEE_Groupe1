# Partie 2 : philosophes sous la supervision d'un superviseur

## Architecture

```
                      GET  /forks/{id}           (disponible ?)
philosopher-service ─ POST /forks/{id}/acquire ─► supervisor-service (port 8090)
   (N instances)      POST /forks/{id}/release        état des N fourchettes
        │
        └─ POST /events ─► monitor-service (port 8080)
```

Le philosophe `i` utilise la fourchette gauche `i` et la fourchette droite `(i + 1) % N`. Le contrat des routes est dans [`docs/api.md`](../api.md#supervisor-service).

Pour ne pas casser la partie 1, le philosophe passe par une interface `Forks` (`take()`, `putDown()`). Chaque partie en fournit une version, choisie par la propriété `philosopher.mode` :

| Mode | Classe | Partie |
|---|---|---|
| `free` | `NoForks` | 1 |
| `supervised` | `SupervisedForks` | 2 |
| `pair` | `PairForks` | 3.1 et 3.2 |

## Implémentation naïve

Côté superviseur, `ForkTable` garde un tableau `holders[f]` (le philosophe qui tient la fourchette `f`, ou `null`). Il n'y a aucune synchronisation, et `release` ne vérifie pas qui rend la fourchette.

Côté philosophe, `SupervisedForks` fait exactement ce que décrit l'énoncé : demander si la gauche est libre, la prendre, puis faire la même chose pour la droite en gardant la gauche. Si une fourchette est refusée, il réessaie 100 ms plus tard.

On lance cette version avec `./run.sh 5 supervised`.

## Les failles, prouvées par des tests

Chaque test réussit quand la faille se produit. Ils sont dans `supervisor-service/src/test/.../NaiveForkTableFlawsTest.java`, sauf le dernier, qui est dans `philosopher-service/src/test/.../SupervisedForksTest.java`.

| Faille | Test | Ce qui se passe | Cause | Correction (partie 3) |
|---|---|---|---|---|
| Interblocage | `naive_allTakeLeftFork_deadlock` | les 5 philosophes prennent leur gauche, aucun n'obtient jamais sa droite | chacun garde une fourchette en attendant l'autre (attente circulaire) | demander les deux fourchettes d'un coup (3.1), de façon atomique (3.2) |
| Double attribution | `naive_sameForkGrantedTwice` | deux philosophes obtiennent la même fourchette | « vérifier puis prendre » n'est pas atomique, deux threads passent le `if` en même temps | section critique avec un verrou (3.2) |
| Libération par un non-détenteur | `naive_releaseByNonHolderIsAccepted`, `naive_releaseByNonHolderAnswers200` | P3 rend la fourchette de P0, puis P1 la prend alors que P0 mange encore | `release` ne vérifie pas le détenteur | refuser avec `403` si ce n'est pas le détenteur (3.2) |
| Aucun contrôle de cohérence | `naive_noConsistencyCheck` | P2 obtient F4, F0 et F2 | le superviseur ne sait pas quelles fourchettes appartiennent à qui | hors du rôle du superviseur d'après l'énoncé, on le note seulement |
| Superviseur indisponible | `naive_supervisorDown_philosopherStaysBlocked` | le philosophe reste bloqué dans `take()`, avec seulement des warnings dans les logs | le client répond « non » quand le superviseur ne répond pas, et le philosophe réessaie à l'infini | point unique de défaillance, supprimé par le protocole distribué (3.3) |

La double attribution est une course : elle n'arrive pas à chaque essai. Pour la rendre reproductible, le test redéfinit la méthode `betweenCheckAndSet()` de `ForkTable` pour attendre 1 ms entre la vérification et la modification, et répète l'expérience 100 fois. Le code du superviseur, lui, ne contient aucune attente.

## L'interblocage observé en vrai

Lancement avec des durées très courtes pour que l'interblocage arrive vite :

```bash
./run.sh 5 supervised --philosopher.min-duration-ms=0 --philosopher.max-duration-ms=20
```

Au bout de quelques secondes, plus rien ne bouge. État des fourchettes (`curl localhost:8090/forks`) après 25 s :

```json
[{"forkId":0,"available":false,"holder":0},
 {"forkId":1,"available":false,"holder":1},
 {"forkId":2,"available":false,"holder":2},
 {"forkId":3,"available":false,"holder":3},
 {"forkId":4,"available":false,"holder":4}]
```

Chaque philosophe `Pi` tient exactement sa fourchette gauche `Fi` et attend sa droite, que tient son voisin. Le tableau de bord affiche les 5 philosophes en « [X] A faim », et c'est toujours le cas 5 s plus tard. Le dernier événement de chaque philosophe dans les logs est un `HUNGRY` :

```
P0 HUNGRY (clock=1)
P1 HUNGRY (clock=19)
P2 HUNGRY (clock=13)
P3 HUNGRY (clock=10)
P4 HUNGRY (clock=1)
```

Les quatre conditions de Coffman sont réunies : exclusion mutuelle (une fourchette n'a qu'un détenteur), attente en gardant une ressource (la gauche), pas de préemption (le superviseur ne reprend jamais une fourchette) et attente circulaire (P0 attend P1, qui attend P2, …, qui attend P0).

## Ce qu'on ne teste pas facilement

La famine est possible : un philosophe peut voir sa fourchette prise par un voisin à chaque nouvelle tentative, puisque rien n'impose d'ordre entre les demandes. Elle est rare et dépend du hasard des durées, donc on ne peut pas la reproduire à coup sûr dans un test. On l'explique plutôt qu'on ne la teste, et le protocole par jetons de la partie 3.3 la traite avec un ordre fondé sur des horodatages.
