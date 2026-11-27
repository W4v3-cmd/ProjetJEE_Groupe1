# Partie 5 : architecture Master–Worker, calcul distribué sur un graphe

## 1. Architecture

```
                 POST /graph/master/degrees
   utilisateur ───────────────────────────► P0 = Master
                                             │  découpe le graphe, envoie les tâches,
                                             │  relance les tâches en échec, rassemble
              ┌──────────────────────────────┼──────────────────────────────┐
              ▼ POST /graph/degree            ▼                              ▼
        P1 = Worker                     P2 = Worker          …         Pn = Worker
     degrés de sa partition         degrés de sa partition       degrés de sa partition
```

On n'a pas créé de nouveau service. Chaque `philosopher-service` sait faire les deux rôles :

- **Worker** : il expose `POST /graph/degree`, `PUT /graph/partitions/{key}` et `POST /graph/bfs-step` (classes `GraphWorkerController` et `DegreeWorker`) ;
- **Master** : le philosophe qui reçoit `POST /graph/master/...` joue ce rôle, et ses Workers sont les autres philosophes de la table (classes `GraphMasterController` et `GraphMaster`).

Les échanges se font en HTTP et en JSON, comme dans le reste du projet. Le contrat complet est dans [`api.md`](../api.md). Le graphe est orienté et généré aléatoirement à partir d'une graine (`Graph.random`), pour pouvoir refaire exactement le même calcul en séquentiel et comparer les résultats.

## 2. Partitionnement et données transmises

On partitionne **par nœud** : le nœud `n` appartient à la partition `n mod P`. Cette répartition est simple, ne demande aucun calcul préalable, et répartit les nœuds de façon équilibrée.

Pour le **degré**, chaque Worker reçoit une `DegreeTask` qui contient :
- `nodes` : les nœuds de sa partition ;
- `from`, `to` : tous les arcs qui touchent au moins un de ses nœuds ;
- `taskId` : un identifiant unique, utilisé pour l'idempotence (voir la section 6).

Pour l'**accessibilité**, chaque Worker reçoit une fois sa partition (`PartitionData` : ses nœuds et leurs successeurs) et la garde en mémoire. Ensuite, à chaque étape, il ne reçoit plus que les nœuds de la frontière.

## 3. Calcul par les Workers

Un Worker parcourt ses arcs et, pour chaque arc `u → v`, ajoute 1 au degré de `u` si `u` est à lui, et 1 au degré de `v` si `v` est à lui. Il renvoie `nodes` et `degrees` au Master.

## 4. Rassemblement, et pourquoi il n'y a pas de double comptage

Un arc dont les deux extrémités sont dans des partitions différentes est envoyé **aux deux** Workers. Chacun ne compte que l'extrémité qui lui appartient. Pour l'arc `u → v` avec `u` chez W1 et `v` chez W2, W1 compte 1 pour `u`, W2 compte 1 pour `v`, et personne ne compte deux fois le même nœud.

Comme les partitions de nœuds sont disjointes, chaque degré est calculé par **exactement un** Worker. Le Master n'a donc rien à additionner : il recopie chaque degré à sa place. Il vérifie aussi qu'aucun nœud n'est reçu deux fois et qu'aucun ne manque (`GraphMaster.merge`). Si c'était le cas, il lèverait une erreur plutôt que de renvoyer un résultat faux.

Ces propriétés sont vérifiées par des tests :
- `PartitionerTest.crossPartitionEdgesAreSentToBothPartitions` : un arc entre deux partitions est envoyé deux fois, les autres une fois ;
- `PartitionerTest.workersResultsRebuildTheSequentialDegrees` : on retrouve exactement le résultat séquentiel avec 1, 2, 3, 7 et 16 partitions ;
- `DegreeWorkerTest.countsOnlyTheEndpointsItOwns`.

L'autre choix possible était de **partitionner par arc** : chaque arc va dans une seule partition, et chaque Worker renvoie des degrés partiels pour toutes les extrémités qu'il voit. Le Master doit alors les additionner, et un même nœud reçoit des contributions de plusieurs Workers. On a gardé le partitionnement par nœud, parce qu'il est réutilisé tel quel pour l'accessibilité, où chaque nœud doit avoir un propriétaire. La section 7 montre ce qu'il coûte.

## 5. Communication entre microservices

Tout passe par HTTP (`HttpWorkerClient`), avec des délais d'attente. Le Master envoie les tâches en parallèle : un thread par tâche en cours, dans `GraphMaster`.

## 6. Worker indisponible ou en retard

Chaque tâche a un délai maximum (`graph.task-timeout-ms`, 5 s par défaut) :

1. Le Master envoie la tâche à un Worker et attend au plus ce délai.
2. Si le Worker ne répond pas, échoue ou est éteint, la tâche est confiée au Worker suivant, jusqu'à 3 tours de tous les Workers.
3. Si le Worker lent finit par répondre, sa réponse arrive après la réattribution. Le Master ne garde **qu'une réponse par `taskId`** (`putIfAbsent`) et ignore les suivantes. Le même morceau du graphe n'est donc jamais compté deux fois.
4. Si aucun Worker ne répond, le calcul échoue avec un message clair, au lieu de renvoyer un résultat incomplet.

Pour l'accessibilité, si le Worker qui garde une partition tombe pendant le parcours, le Master recharge cette partition sur un autre Worker et rejoue l'étape.

| Test | Situation | Résultat |
|---|---|---|
| `tasksOfADeadWorkerAreReassigned` | un Worker sur 3 en panne, 6 tâches | ses 2 tâches réattribuées, résultat exact |
| `lateResultIsIgnoredAndCountedOnce` | un Worker répond en 600 ms, délai à 200 ms | tâche relancée ailleurs, résultat exact |
| `allWorkersDeadFailsInsteadOfReturningAWrongResult` | tous les Workers en panne | erreur explicite |
| `reachabilitySurvivesAWorkerCrashDuringTheSearch` | un Worker tombe en plein parcours | partition déplacée, résultat exact |
| `GraphIT.deadWorkerTasksAreReassigned` | un vrai philosophe arrêté, en HTTP | degré et accessibilité exacts, réattributions comptées |
| `GraphIT.slowWorkerTasksAreReassigned` | un vrai philosophe répond en 3 s, délai à 500 ms | résultat exact en moins de 3 s |

## 7. Performances

Mesures avec `GraphBenchmarkIT`, sur un Apple M1 (8 cœurs, 8 Go). Les 8 Workers sont de vrais philosophes reliés en HTTP, mais ils tournent dans le même processus que le Master, et donc **sur les mêmes 8 cœurs**. Chaque temps est la médiane de 3 mesures, après une mesure d'échauffement. Le temps distribué comprend le découpage, l'envoi en JSON, le calcul et le rassemblement.

Pour faire varier le rapport entre calcul et communication, une tâche peut simuler un calcul plus coûteux par arc (`workPerEdge` opérations). Avec `0`, on mesure le vrai calcul du degré.

### Degré

| arcs | calcul par arc | séquentiel | 1 Worker | 2 Workers | 4 Workers | 8 Workers |
|---|---|---|---|---|---|---|
| 10 000 | réel | 1 ms | 5 ms | 5 ms | 6 ms | 7 ms |
| 100 000 | réel | 4 ms | 13 ms | 13 ms | 13 ms | 13 ms |
| 1 000 000 | réel | 52 ms | 124 ms | 102 ms | 79 ms | 81 ms |
| 100 000 | 2 000 opérations | 80 ms | 97 ms | 73 ms (×1,10) | 46 ms (×1,74) | 43 ms (×1,86) |
| 1 000 000 | 2 000 opérations | 967 ms | 1 079 ms | 779 ms (×1,24) | 490 ms (×1,97) | 398 ms (×2,43) |
| 100 000 | 20 000 opérations | 800 ms | 815 ms | 633 ms (×1,26) | 385 ms (×2,08) | 328 ms (×2,44) |

### Accessibilité

Graphe de 200 000 nœuds et 1 000 000 d'arcs, de 0 vers 199 999 (7 niveaux de parcours) :

| | séquentiel | 1 Worker | 2 Workers | 4 Workers | 8 Workers |
|---|---|---|---|---|---|
| temps | 57 ms | 260 ms | 227 ms | 192 ms | 217 ms |

### Analyse et limites du parallélisme

1. **Pour le vrai calcul du degré, distribuer ne sert à rien.** Compter les arcs ne coûte presque rien (52 ms pour un million d'arcs), alors qu'il faut d'abord découper le graphe et l'envoyer en JSON. La communication coûte plus que le calcul : même avec 8 Workers, on reste plus lent que le calcul séquentiel. Distribuer n'est rentable que si le calcul par donnée est plus coûteux que son transport.
2. **Quand le calcul est coûteux, on gagne, mais moins que le nombre de Workers.** Avec 20 000 opérations par arc, on va 2,4 fois plus vite avec 8 Workers, pas 8 fois. Il y a trois raisons :
   - **Le partitionnement par nœud double le travail sur les arcs entre partitions.** Avec `P` partitions aléatoires, une fraction `1 − 1/P` des arcs relie deux partitions et est traitée deux fois. Le travail total vaut `E × (2 − 1/P)`, donc le gain maximal est `P / (2 − 1/P)` : ×1,33 avec 2 Workers, ×2,29 avec 4, ×4,27 avec 8. Les mesures avec 2 Workers (×1,24 à ×1,26) sont très proches de ce plafond de ×1,33. Un partitionnement par arc supprimerait ce doublement, mais obligerait le Master à additionner des degrés partiels.
   - **La partie séquentielle (loi d'Amdahl)** : le découpage du graphe, la conversion en JSON et le rassemblement sont faits par le Master seul, et ne vont pas plus vite avec plus de Workers.
   - **Les Workers partagent les mêmes 8 cœurs** que le Master, la conversion JSON et le ramasse-miettes. Au-delà de 4 Workers, il ne reste presque plus de cœurs libres : 8 Workers apportent peu par rapport à 4 (×2,08 contre ×2,44).
3. **Un seul Worker est toujours plus lent que le calcul séquentiel.** On paie toute la communication sans aucun parallélisme : c'est le coût de base de l'architecture.
4. **L'accessibilité est limitée par la latence, pas par le calcul.** Chaque niveau du parcours demande un aller-retour vers les Workers, et le Master doit attendre toutes les partitions avant de passer au niveau suivant : c'est une barrière de synchronisation. Le temps mesuré comprend aussi l'envoi des partitions, refait à chaque requête. Le parcours ne fait que 7 niveaux, mais le calcul par niveau est trop léger pour compenser ces coûts. Cette approche ne deviendrait intéressante que pour des graphes trop gros pour tenir dans la mémoire d'une seule machine. Dans ce cas, on chargerait les partitions une fois pour toutes, et on ne paierait plus que les étapes.

En résumé, l'architecture Master–Worker est correcte (résultats identiques au calcul séquentiel, y compris avec des pannes), mais elle n'accélère que les calculs où le travail par donnée est nettement plus coûteux que son transport. Les facteurs limitants sont le doublement des arcs entre partitions, la partie séquentielle du Master et le nombre de cœurs réellement disponibles.

Pour relancer les mesures :

```bash
cd ProjetJEE
./mvnw verify -pl integration-tests -am -Dbenchmark=true -Dtest=GraphBenchmarkIT -Dsurefire.failIfNoSpecifiedTests=false
```

## 8. Accessibilité parallélisée

On utilise un parcours en largeur synchronisé niveau par niveau (`GraphMaster.reachable`) :

1. le Master charge une partition sur chaque Worker (ses nœuds et leurs successeurs) ;
2. la frontière contient d'abord `s` seul ;
3. à chaque niveau, le Master regroupe les nœuds de la frontière par partition, et envoie **en parallèle** à chaque Worker concerné les nœuds qui lui appartiennent ;
4. chaque Worker renvoie les successeurs de ces nœuds ;
5. le Master garde ceux qui n'ont pas encore été visités : ils forment la frontière suivante ;
6. on s'arrête quand `t` est visité (accessible) ou quand la frontière est vide (non accessible).

Les résultats sont comparés au parcours séquentiel sur 5 graphes aléatoires et 4 paires `(s, t)` chacun, accessibles ou non (`distributedReachabilityMatchesSequentialBfs`), et en HTTP (`GraphIT`).

## Tests de la partie 5

| Classe | Tests | Contenu |
|---|---|---|
| `GraphTest` | 3 | degrés et parcours séquentiels de référence, graphe reproductible |
| `PartitionerTest` | 7 | chaque nœud dans une seule partition, arcs entre partitions envoyés aux deux, résultat exact pour 1 à 16 partitions |
| `DegreeWorkerTest` | 3 | un Worker ne compte que ses extrémités, étape de parcours, partition inconnue |
| `GraphMasterTest` | 6 | calcul exact, Worker en panne, Worker lent, tous en panne, accessibilité, panne en plein parcours |
| `GraphIT` | 3 | tout en HTTP avec de vrais philosophes, Worker arrêté, Worker lent |
| `GraphBenchmarkIT` | 2 | mesures de performance, désactivées par défaut |
