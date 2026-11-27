# Partie 4 : tests unitaires et tests d'intégration

## Vue d'ensemble

Le projet compte 75 tests, répartis dans 22 classes. On les lance tous avec une seule commande :

```bash
cd ProjetJEE
./mvnw verify      # Java 21, environ 56 s
```

| Type (énoncé) | Nombre | Outils | Où |
|---|---|---|---|
| 1. Unitaires | 51 | JUnit 5, Mockito, `@WebMvcTest`, `MockRestServiceServer` | chaque module |
| 2. Intégration | 4 | plusieurs vrais services Spring Boot démarrés ensemble, reliés en HTTP | module `integration-tests` |
| 3. Concurrence | 12 | `ExecutorService`, `CountDownLatch`, compteur d'utilisateurs par fourchette | superviseur, moniteur, jetons, ZooKeeper, HTTP |
| 4. Résilience | 8 | réseau simulé (pertes, doublons, coupure), services éteints ou en retard, ZooKeeper embarqué | philosophe, intégration |

Un test peut entrer dans deux catégories. Dans ce tableau, chaque test n'est compté qu'une fois, dans sa catégorie principale. Par exemple, le module `integration-tests` contient 6 tests : 4 sont comptés en intégration, 1 en concurrence (requêtes HTTP simultanées) et 1 en résilience (superviseur en retard).

## 1. Tests unitaires

Chaque classe est testée seule. Ses dépendances sont remplacées par des mocks Mockito, ou par un faux serveur HTTP (`MockRestServiceServer`).

| Fonctionnalité de l'énoncé | Tests |
|---|---|
| Traitement des demandes horodatées | `TokenNodeTest` : horloge de Lamport (`clock = max + 1`), priorité à la plus ancienne demande, départage par l'id à horodatage égal, vieille demande déjà servie ignorée, diffusion de la demande à tous les pairs |
| Gestion des jetons | `TokenNodeTest` : jeton cédé ou gardé selon la priorité, rien n'est cédé pendant un repas, jeton reçu en double ignoré grâce au numéro de séquence, envoi réessayé en cas d'échec, fin de repas renvoyée à qui envoie un jeton inutile |
| Attribution et libération des fourchettes | `ForkTableTest`, `LockedForkTableTest`, `SupervisedForksTest`, `PairForksTest`, `PhilosopherTest` (ordre HUNGRY, `take()`, EATING, DONE, `putDown()`) |
| Traitement des erreurs | `ForkControllerTest` (fourchette inconnue → 404, refus → 409 ou 403), `EventControllerTest` (événement invalide → 400), `SupervisorClientTest` et `MonitorClientTest` (service injoignable : réponse « non », sans exception) |
| Démarrage de chaque service | `*ApplicationTests`, et `PhilosopherApplicationTests` vérifie que chaque `philosopher.mode` crée la bonne stratégie de fourchettes |

## 2. Tests d'intégration

Le module `integration-tests` démarre de vrais microservices dans le même processus : moniteur, superviseur et 5 philosophes, chacun avec son propre serveur web sur un port libre (classe `Cluster`). Ils se parlent en HTTP exactement comme avec `run.sh`.

Pour vérifier l'exclusion mutuelle de bout en bout, on part des événements reçus par le vrai moniteur. Un philosophe envoie EATING après avoir pris ses fourchettes et DONE avant de les rendre. Si les intervalles EATING → DONE de deux voisins se chevauchent, ils ont donc partagé une fourchette (classe `Meals`).

| Test | Services | Ce qui est vérifié |
|---|---|---|
| `FreePhilosophersIT` | moniteur + 5 philosophes (partie 1) | les événements arrivent au moniteur, et des voisins mangent en même temps (normal sans ressource partagée) |
| `naiveSupervisor_deadlockHappensOverHttp` | moniteur + superviseur naïf + 5 philosophes (partie 2) | l'interblocage arrive : les 5 restent sur HUNGRY et plus aucun événement n'arrive |
| `lockedSupervisor_mutualExclusionAndProgress` | moniteur + superviseur verrouillé + 5 philosophes (partie 3.2) | au moins 10 repas chacun en 5 s, aucun chevauchement entre voisins |
| `fivePhilosophersOverHttp_...` (`TokenProtocolIT`) | moniteur + 5 philosophes en mode jetons (partie 3.3) | diffusion (P0 reçoit les demandes des autres), transfert (P0 obtient le jeton de F1), exclusion mutuelle, progrès et équité |

Résultat du test des jetons en HTTP sur trois passages : de 51 à 75 repas par philosophe en 5 s selon le passage, avec au plus 3 repas d'écart entre le plus et le moins servi, et aucun chevauchement.

## 3. Tests de concurrence

Principe commun : plusieurs threads demandent à manger en même temps. Pendant chaque repas, on incrémente un compteur par fourchette utilisée. Si un compteur dépasse 1, deux philosophes utilisent la même fourchette et on compte une violation.

| Test | Situation | Résultat |
|---|---|---|
| `naive_allTakeLeftFork_deadlock` | 5 threads prennent chacun leur gauche en même temps | interblocage (attendu en partie 2) |
| `naive_sameForkGrantedTwice`, `naive_pairRequestStillRaces` | 2 threads, même fourchette, 100 essais, sans verrou | la faille se produit (attendu en parties 2 et 3.1) |
| `locked_sameForkNeverGrantedTwice`, `locked_sharedForkNeverGrantedToTwoPairs` | mêmes scénarios avec verrou | jamais de double attribution |
| `locked_pairRequests_noDeadlockAndMutualExclusion` | 5 threads × 200 repas | 0 violation, pas d'interblocage |
| `lockedSupervisor_concurrentHttpRequests_neverShareAFork` | 5 clients HTTP × 100 repas sur le vrai superviseur | 0 violation |
| `fivePhilosophers_mutualExclusion_noDeadlock_fairness` | jetons, 5 philosophes, 3 s | 103 à 105 repas chacun, 0 violation |
| `twoPhilosophersSharingBothForks`, `tenPhilosophers` | jetons, 2 et 10 philosophes | 0 violation, tout le monde mange |
| `fivePhilosophers_mutualExclusion_noDeadlock` (ZooKeeper) | 5 clients ZooKeeper, 3 s | 27 à 60 repas chacun, 0 violation |
| `concurrentAddsLoseNoEvent` (moniteur) | 10 threads × 1 000 événements en même temps | aucun événement perdu |

Pour rendre visibles les courses des versions naïves, les tests élargissent la fenêtre entre « vérifier » et « modifier » avec une pause de 1 ms (méthode `betweenCheckAndSet()` redéfinie dans le test). Sans cette pause, la course existe, mais elle est trop rare pour être observée de façon fiable, surtout à travers HTTP.

## 4. Tests de résilience

| Test | Panne simulée | Comportement vérifié |
|---|---|---|
| `lostMessagesAndDuplicatedTokens` | 30 % des demandes et fins de repas perdues, 30 % des jetons renvoyés alors qu'ils étaient déjà arrivés | 74 à 114 repas chacun en 4 s, 0 violation : les renvois compensent les pertes, et les numéros de séquence éliminent les doublons |
| `philosopherCutOffThenBack` | P2 coupé du réseau pendant 800 ms | ses voisins attendent, puis tout le monde remange après son retour, 0 violation |
| `failedTokenTransferIsRetried` | les deux premiers envois d'un jeton échouent | le jeton est renvoyé jusqu'à réussir |
| `philosophersWaitForALateSupervisorThenEat` | le superviseur démarre 1,5 s après les philosophes | personne ne plante ni ne mange avant, puis tout le monde mange |
| `naive_supervisorDown_philosopherStaysBlocked` | superviseur éteint | le philosophe reste bloqué sans erreur visible (faille documentée en partie 2) |
| `unreachableMonitorDoesNotThrow`, `unreachableSupervisorAnswersNo` | service injoignable | le client répond « non » au lieu de lever une exception ; délais maximum de 1 s pour la connexion et 2 s pour la réponse |
| `crashedPhilosopherReleasesItsForksAutomatically` | un client ZooKeeper tombe en tenant ses verrous | sa session se ferme et ses verrous sont libérés : l'autre philosophe mange |

Les délais de réponse sont simulés dans le réseau en mémoire (0 à 2 ms aléatoires sur chaque message). Les interruptions de communication sont simulées par la coupure de P2 et par les services éteints ou démarrés en retard.

## 5. Analyse des résultats

### Stabilité

La suite complète a été lancée 3 fois de suite : 75 tests réussis à chaque fois, en 55 à 58 s. Les tests qui dépendent du temps (nombre de repas, interblocage) utilisent des seuils larges, par exemple « au moins 10 repas » alors qu'on en observe 50 à 100. Ils ne doivent donc échouer qu'en cas de vrai problème.

Ces tests ont trouvé deux vrais bugs dans le protocole par jetons : une tempête de messages et des demandes périmées. Ils sont décrits dans [`partie-3.md`](partie-3.md). Dans les deux cas, la sûreté tenait (aucune fourchette partagée), mais pas la vivacité. Ce sont exactement les problèmes qu'une simple relecture du code n'avait pas repérés.

### Ce que les tests vérifient vraiment, et ce qu'ils ne peuvent pas prouver

| Propriété | Ce que montrent les tests | Ce qui demanderait une vérification formelle |
|---|---|---|
| Exclusion mutuelle (sûreté) | aucune violation sur des dizaines de milliers de repas, avec pertes, doublons et coupures | un test n'observe que les entrelacements qui se sont produits. Pour prouver qu'aucun entrelacement ne viole la propriété, il faudrait un invariant vérifié sur tous les états, par exemple avec TLA+ et son vérificateur TLC. L'argument informel est dans `conception-jetons.md` |
| Absence d'interblocage (vivacité) | tout le monde continue de manger pendant la durée du test | « finira toujours par manger » porte sur des exécutions infinies : un test de 3 s ne peut que constater qu'il n'y a pas eu de blocage pendant 3 s. Il faudrait un model checker (TLA+, SPIN) |
| Absence de famine et équité | écart faible entre philosophes (moins de 5 % pour les jetons), sauf avec ZooKeeper où P0 et P4 sont nettement moins servis | prouver une borne d'attente demande une preuve sur l'ordre des horodatages de Lamport, et des hypothèses d'équité sur le réseau |
| Présence des failles naïves | reproduites de façon fiable (interblocage, double attribution, libération par un tiers) | rien de plus : un seul contre-exemple suffit à prouver qu'une propriété est fausse |

En résumé, les tests peuvent montrer qu'une propriété est fausse (un contre-exemple suffit), mais pas qu'elle est vraie dans tous les cas. Ils nous donnent une forte confiance pour la sûreté, et une confiance raisonnable pour la vivacité dans les conditions testées.

### Limites de la stratégie de test

- Les tests d'intégration font tourner tous les services dans un seul processus Java, sur la même machine. On teste donc le vrai HTTP, mais pas un vrai réseau (latences réelles, partitions entre machines). Testcontainers, cité dans les ressources de l'énoncé, permettrait de lancer chaque service dans son propre conteneur, mais Docker n'était pas disponible sur notre machine de développement. Ce sera possible avec la partie 6.
- La vérification de l'exclusion mutuelle par les événements du moniteur repose sur une seule horloge. C'est valable parce que tous les services tournent dans le même processus. Sur plusieurs machines, les horloges physiques ne seraient pas synchronisées, et il faudrait raisonner avec les horloges logiques.
- La panne définitive d'un philosophe qui détient des jetons n'est pas gérée par notre protocole. On ne la teste donc pas comme un succès : c'est une limite connue, documentée en partie 3. Seule la panne temporaire (coupure puis retour) est testée.
- Les tests de concurrence dépendent de l'ordonnanceur de threads. Ils sont stables sur 3 passages, mais une machine très chargée pourrait les ralentir. Les seuils ont été choisis larges pour cette raison.
- Les délais simulés sont courts (quelques millisecondes). On n'a pas testé de très longs délais, par exemple un pair qui met plus de 2 s à répondre et déclenche des renvois en cascade.
