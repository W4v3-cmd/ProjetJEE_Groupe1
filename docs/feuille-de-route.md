# Feuille de route – ProjetJEE Groupe 1

## Vue d'ensemble

Le projet se découpe en 7 lots de travail (L0 à L6) qui suivent les parties de l'énoncé. Seul le socle commun (L0) bloque tout le monde : une fois posé, les lots peuvent avancer en parallèle.

**Objectif :** simuler le dîner des philosophes en microservices Spring Boot, du cas naïf (aucun partage) jusqu'à un protocole distribué d'exclusion mutuelle par jetons, puis l'étendre à du calcul distribué (Master–Worker) et à un déploiement DevOps.

**Microservices visés :**

- `philosopher-service` : lancé N fois, une instance par philosophe. Il fait évoluer le philosophe dans le cycle penser → avoir faim → manger.
- `monitor-service` : reçoit les événements HUNGRY / EATING / DONE horodatés et affiche le tableau de bord.
- `supervisor-service` : gère l'état des fourchettes (parties 2 et 3.1–3.2 uniquement).
- ZooKeeper (partie 3.4) et Kafka (partie 6) : des briques d'infrastructure, pas du code à écrire.

**Ordre et dépendances :**

1. **L0 Socle commun** : à faire en premier, en 1 à 2 jours, par une seule personne.
2. **L1 Philosophes gâtés** : démarre dès que L0 est fusionné.
3. **L2 Superviseur naïf**, puis **L3 Verrou**, qui modifie le code de L2.
4. **L4 Protocole par jetons**, puis **L4b ZooKeeper**, qui sert de comparaison.
5. **L5 Master–Worker** : indépendant des fourchettes et faisable en parallèle de L2 à L4.
6. **L6 DevOps** : la CI démarre dès L0, et Docker/Kubernetes/Kafka arrivent une fois les services stables.
7. **Tests (partie 4) et rapport** : transverses, chaque lot livre ses propres tests et sa section de rapport.

## Organisation et conventions

Toute contribution passe par une branche et une Pull Request relue par un autre membre. `main` doit toujours compiler et passer les tests.

**Structure du dépôt** : un projet Maven multi-modules, un module par microservice.

```
ProjetJEE/
├── pom.xml                 (parent, packaging pom)
├── common/                 (DTO partagés : Event, EventType, ForkRequest…)
├── philosopher-service/
├── monitor-service/
├── supervisor-service/
├── graph-service/          (Master–Worker, ou rôle activé dans philosopher-service)
└── deploy/                 (docker-compose, manifests Kubernetes)
docs/                       (rapport, schémas, résultats de tests)
```

**Workflow Git :**

- Une branche par tâche : `feature/L1-monitor-dashboard`, `fix/L3-race-condition`…
- Une PR par tâche, avec au moins 1 relecteur. On fusionne seulement si la CI est verte.
- Une issue GitHub par tâche de ce document, assignée à son responsable. On suit l'avancement dans un GitHub Project (tableau Kanban).
- Messages de commit en français, à l'impératif : « Ajoute l'endpoint POST /events ».

**Contrats partagés, à figer dans L0 avant de coder** : ils permettent à chacun de travailler sans attendre les autres.

- Événement : `{ philosopherId, type: HUNGRY|EATING|DONE, clock, timestamp }` envoyé en `POST /events` au moniteur.
- Fourchettes : `POST /forks/{id}/acquire`, `POST /forks/{id}/release`, `GET /forks/{id}` sur le superviseur.
- Configuration d'un philosophe : `philosopher.id`, `philosopher.count`, `server.port`, `monitor.url`, `supervisor.url`, `peers` (liste des URL des autres philosophes, pour L4).
- Ports : moniteur 8080, superviseur 8090, philosophes 8081 + id.

**Conventions de code :** Java 21 et Spring Boot 4.2 (versions du dépôt), `RestClient` pour les appels HTTP, Lombok autorisé, tests JUnit 5 + Mockito, et des logs via SLF4J (jamais de `System.out`).

## Lots de travail

Chaque lot a un responsable unique, des tâches à cocher et un critère de fin vérifiable. Un lot est terminé quand son code, ses tests et sa section de rapport sont fusionnés.

### L0 — Socle commun

- [x] Transformer `ProjetJEE` en projet Maven multi-modules (pom parent + modules vides)
- [x] Créer le module `common` avec les DTO et enums partagés
- [x] Figer les contrats d'API (section précédente) dans `docs/api.md`
- [x] Workflow GitHub Actions minimal : `./mvnw verify` à chaque PR (fait en L6)
- [ ] Créer les issues et le tableau GitHub Project (optionnel, non demandé par l'énoncé)

**Fini quand :** `./mvnw verify` passe en CI et chaque module démarre une application vide.

### L1 — Philosophes gâtés (partie 1)

- [x] `monitor-service` : `POST /events` avec un stockage thread-safe (`ConcurrentHashMap`)
- [x] `monitor-service` : tableau de bord Thymeleaf (état courant de chaque philosophe + historique trié par horloge)
- [x] `philosopher-service` : boucle penser/faim/manger dans un thread dédié, durées aléatoires
- [x] Horloge logique locale (`AtomicLong`) incrémentée avant chaque événement
- [x] Client HTTP vers le moniteur, qui ne fait pas planter le philosophe si le moniteur est indisponible
- [x] Script de lancement de N philosophes (`ProjetJEE/run.sh`)
- [x] Tests : ordre HUNGRY → EATING → DONE et horloge croissante (Mockito), contrôleur du moniteur (`@WebMvcTest`)

**Fini quand :** 5 philosophes tournent et le tableau de bord montre plusieurs philosophes qui mangent en même temps.

### L2 — Superviseur naïf (partie 2)

Guide pas à pas : [`docs/guide-partie-2.md`](guide-partie-2.md). Contrat d'API déjà figé : [`docs/api.md`](api.md#supervisor-service).

- [x] Étapes 1–3 : `supervisor-service` (`ForkTable` naïf + `ForkController`)
- [x] Étape 4 : `SupervisorClient` côté philosophe
- [x] Étape 5 : interface `Forks` (`NoForks` / `SupervisedForks`) branchée dans `Philosopher`, partie 1 toujours fonctionnelle
- [x] Étape 6 : `./run.sh 5 supervised`
- [x] Étape 7 : jeu de tests qui prouve les 5 failles (interblocage, double attribution, libération par un non-détenteur, aucun contrôle de cohérence, superviseur indisponible)
- [x] Étape 8 : interblocage observé en vrai, avec capture
- [x] Étape 9 : `docs/rapport/partie-2.md`

**Fini quand :** chaque faille listée est reproduite par un test, et la partie 1 fonctionne toujours.

### L3 — Section critique et verrou (partie 3.1–3.2)

- [x] Endpoint de demande atomique des deux fourchettes Fᵢ et Fᵢ₊₁
- [x] 3.1 sans verrou : test de concurrence (`ExecutorService` + `CountDownLatch`) qui montre une double attribution
- [x] 3.2 avec verrou : `synchronized` ou `ReentrantLock` sur la vérification + réservation
- [x] Comparer un verrou global et un verrou par fourchette (risque d'interblocage, ordre d'acquisition)
- [x] Le même test de concurrence passe désormais 1000 fois de suite

**Fini quand :** le test échoue sans verrou et réussit avec.

### L4 — Protocole distribué par jetons (partie 3.3), le lot le plus lourd

- [x] Conception écrite d'abord : règle d'attribution des 2 fourchettes, horloge de Lamport, file des demandes, règle de transfert de jeton (par exemple inspirée de Ricart–Agrawala ou de Suzuki–Kasami)
- [x] Diffusion `POST /requests` à tous les pairs, avec id et horodatage
- [x] Réception et mémorisation des demandes, priorité par (horloge, id)
- [x] Transfert de jeton `POST /tokens/{forkId}` et section critique locale thread-safe
- [x] Timeouts et retransmission des demandes perdues
- [x] Preuve informelle : exclusion mutuelle, absence d'interblocage (ordre total), absence de famine (équité par horodatage)
- [x] Traces d'exécution envoyées au moniteur et analysées

**Fini quand :** avec 5 philosophes ou plus en concurrence pendant 10 minutes, aucune fourchette n'est détenue par deux philosophes à la fois et chaque philosophe mange.

### L4b — ZooKeeper (partie 3.4)

- [x] ZooKeeper via Docker, client Apache Curator
- [x] Une fourchette = un `InterProcessMutex` ; acquisition dans un ordre global pour éviter l'interblocage
- [x] Comparaison avec L4 : latence, nombre de messages, tolérance aux pannes, complexité du code

**Fini quand :** le profil ZooKeeper tourne avec les mêmes tests de concurrence que L4 et le tableau comparatif est rédigé.

### L5 — Master–Worker sur un graphe (partie 5)

- [x] Générateur ou chargeur de grand graphe
- [x] Partitionnement par nœuds (par exemple hash de l'id), chaque Worker reçoit ses nœuds et leurs listes d'adjacence
- [x] Calcul du degré par les Workers, agrégation par le Master sans double comptage (chaque nœud a un seul propriétaire)
- [x] Gestion d'un Worker en panne ou lent : timeout et réassignation, résultats idempotents par id de tâche
- [x] Accessibilité s → t parallélisée (BFS par niveaux distribué entre Workers)
- [x] Mesures de performance selon le nombre de Workers et la taille du graphe

**Fini quand :** les résultats sont identiques à un calcul séquentiel de référence, y compris quand un Worker est tué en cours de calcul.

### L6 — DevOps (partie 6)

- [x] Un Dockerfile par service et un `docker-compose.yml` qui lance tout (N philosophes, moniteur, superviseur, ZooKeeper, Kafka)
- [x] Kafka : envoi des événements vers le moniteur en asynchrone, en remplacement ou en complément du HTTP
- [x] Manifests Kubernetes (validés par kubeconform, pas encore testés sur un cluster) (Deployment / StatefulSet pour les philosophes, Service)
- [x] CI/CD GitHub Actions (écrite et validée, pas encore exécutée sur GitHub) : build, tests, image Docker
- [x] Supervision : Actuator + health checks, logs centralisés

**Fini quand :** un nouveau clone démarre tout le système avec une seule commande documentée dans le README.

## Répartition à 4 : choisir un poste

On est 4. Il y a 4 postes ci-dessous, chacun avec ses premières étapes. Choisissez celui qui vous intéresse, mettez votre pseudo GitHub dans la colonne « Pris par », et lancez-vous. L0 et L1 sont déjà faits, on peut donc partir directement de `main`.

| Poste | Maintenant | Ensuite | Pris par |
| --- | --- | --- | --- |
| 1 | Partie 2, côté philosophe | L3 (verrous), avec le poste 2 | _à remplir_ |
| 2 | Partie 2, côté superviseur | L3 avec le poste 1, puis L4b (ZooKeeper) | _à remplir_ |
| 3 | Partie 3.3 : concevoir le protocole par jetons | L4 : l'implémenter | _à remplir_ |
| 4 | Partie 5 : Master–Worker sur un graphe | L6 : DevOps | _à remplir_ |

Les tests et le rapport sont l'affaire de tout le monde : chacun écrit les tests de son poste et sa partie de rapport dans `docs/rapport/`, et relit la PR d'un autre.

### Comment prendre un poste

1. Modifier ce tableau pour mettre son pseudo GitHub dans « Pris par ». On peut le faire directement sur GitHub avec le crayon, en commitant sur une branche puis en ouvrant une PR.
2. Prévenir le groupe, pour que deux personnes ne prennent pas le même poste.
3. Créer sa branche depuis `main` à jour :
   ```bash
   git checkout main && git pull
   git checkout -b feature/L2-philosophe      # adapter le nom au poste
   ```
4. Ouvrir une PR à chaque étape importante, relue par quelqu'un d'autre avant la fusion.

### Poste 1 : partie 2, côté philosophe

Tout est dans [`guide-partie-2.md`](guide-partie-2.md). Ce poste fait les étapes 0, 4, 5, 6 et 8 :

1. Étape 0 : préparer sa branche et vérifier que `./mvnw verify` passe.
2. Étape 4 : écrire `SupervisorClient`, qui appelle le superviseur.
3. Étape 5 : ajouter l'interface `Forks` (`NoForks`, `SupervisedForks`) et la brancher dans `Philosopher`, sans casser la partie 1.
4. Étape 6 : ajouter le mode `supervised` à `run.sh`.
5. Étape 8 : provoquer l'interblocage en vrai et faire une capture pour le rapport.

Le contrat du superviseur est déjà dans `api.md`, donc on peut avancer sans attendre le poste 2 : il suffit de mocker `SupervisorClient` dans les tests.

### Poste 2 : partie 2, côté superviseur

Toujours dans [`guide-partie-2.md`](guide-partie-2.md), ce poste fait les étapes 0, 1, 2, 3 et 7 :

1. Étape 0 : préparer sa branche.
2. Étape 1 : créer le module `supervisor-service` en copiant `monitor-service`.
3. Étape 2 : écrire `ForkTable`, volontairement sans aucune protection.
4. Étape 3 : écrire `ForkController` en suivant `api.md` à la lettre.
5. Étape 7 : écrire les 5 tests qui prouvent les failles. C'est le livrable principal de la partie 2.

Les étapes 9 (rapport) et 10 (PR) se font avec le poste 1.

### Poste 3 : partie 3.3, concevoir le protocole par jetons

C'est la partie la plus difficile du projet. Le code dépend de la partie 2 (l'interface `Forks`), mais la conception peut commencer tout de suite, sur papier.

1. Lire la partie 3.3 de l'énoncé et les notes sur l'exclusion mutuelle distribuée citées dans ses ressources : https://people.cs.rutgers.edu/~pxk/classes/417/notes/mutex.html
2. Regarder comment fonctionnent les horloges de Lamport et les algorithmes de Ricart–Agrawala et de Suzuki–Kasami, et voir comment les adapter à deux jetons par repas.
3. Écrire `docs/conception-jetons.md`, qui doit répondre à ces questions :
   - Quelles deux fourchettes un philosophe demandeur reçoit-il ? (c'est la « règle d'attribution » de l'énoncé)
   - Quels messages s'échangent les philosophes, et avec quels champs (id, horodatage) ?
   - Quand un philosophe qui détient un jeton doit-il le céder ?
   - Que se passe-t-il quand deux demandes arrivent en même temps ? Comment l'horodatage les départage-t-il ?
   - Que se passe-t-il si un message se perd (délai d'attente, renvoi) ?
   - Pourquoi une fourchette ne peut jamais être utilisée par deux philosophes à la fois ?
   - Pourquoi il ne peut pas y avoir d'interblocage, ni de famine ?
4. Dérouler le protocole à la main sur un exemple à 3 philosophes qui demandent en même temps, et mettre ce déroulé dans le document.
5. Faire relire `conception-jetons.md` par le groupe en PR, avant d'écrire du code.
6. Ajouter les nouvelles routes entre philosophes dans `api.md` (par exemple `POST /requests` et `POST /tokens/{forkId}`).
7. Une fois la partie 2 fusionnée, implémenter le protocole comme une nouvelle version de `Forks` (`TokenForks`), avec ses tests.

### Poste 4 : partie 5, Master–Worker sur un graphe

Cette partie n'a rien à voir avec les fourchettes, elle peut donc démarrer tout de suite. D'après l'énoncé, un philosophe joue le rôle de Master et les autres celui de Workers. On peut donc ajouter un rôle à `philosopher-service` (par exemple `philosopher.role=master|worker`) plutôt que créer un nouveau service.

1. Lire la partie 5 de l'énoncé.
2. Écrire le contrat dans `api.md` : la route par laquelle le Master envoie une tâche à un Worker, et le format du résultat.
3. Écrire un générateur de graphe (nombre de nœuds et d'arêtes en paramètres) et un calcul des degrés séquentiel, sans réseau. Il servira de référence pour vérifier le résultat distribué.
4. Choisir le partitionnement : par exemple, le nœud `n` appartient au Worker `n % nombreDeWorkers`, et chaque Worker reçoit ses nœuds avec leurs listes d'adjacence.
5. Côté Worker : calculer le degré de ses nœuds et renvoyer le résultat.
6. Côté Master : envoyer les tâches, rassembler les résultats et comparer avec le calcul de référence. Expliquer dans le rapport pourquoi il n'y a pas de double comptage (chaque nœud a un seul propriétaire).
7. Gérer un Worker lent ou en panne : délai d'attente, réattribution de la tâche, et un identifiant par tâche pour ignorer un résultat arrivé deux fois.
8. Mesurer le temps de calcul en faisant varier le nombre de Workers et la taille du graphe, et mettre les résultats dans le rapport.
9. Paralléliser l'accessibilité (existe-t-il un chemin de `s` à `t` ?), par exemple avec un parcours en largeur niveau par niveau réparti entre les Workers.

### Planning indicatif

```mermaid
gantt
    title Planning des postes (semaines relatives à partir de maintenant)
    dateFormat X
    axisFormat S%s
    section Poste 1
    Partie 2 côté philosophe      :0, 2
    L3 verrous                     :2, 4
    section Poste 2
    Partie 2 côté superviseur     :0, 2
    L3 verrous                     :2, 4
    L4b ZooKeeper                  :4, 6
    section Poste 3
    Conception des jetons         :0, 2
    L4 implémentation             :crit, 2, 6
    section Poste 4
    Partie 5 Master–Worker        :0, 4
    L6 DevOps                      :4, 7
    section Tous
    Tests partie 4 et rapport     :5, 8
```

Le poste 3 est sur le chemin critique : si la conception des jetons prend du retard, tout le reste du projet aussi.

**Jalons :**

1. Fin S2 : partie 2 terminée avec ses failles prouvées, conception des jetons relue par le groupe.
2. Fin S4 : partie 3.1–3.2 (verrous) terminée, calcul des degrés Master–Worker fonctionnel.
3. Fin S6 : protocole par jetons et ZooKeeper fonctionnels.
4. Fin S7 : Docker, Kafka, Kubernetes et CI en place, campagne de tests de la partie 4.
5. S8 : rapport final, README, répétition de la soutenance.

Question ouverte : la date de rendu n'est pas connue, et les semaines sont à recaler dessus.

## Livrables transverses et vigilance

Les trois livrables attendus (code, rapport, tests) se construisent au fil des lots, pas à la fin.

**Tests (partie 4) : qui fait quoi**

| Type de test | Outils | Porté par |
| --- | --- | --- |
| Unitaires | JUnit 5, Mockito | Chacun pour son poste |
| Intégration multi-services | `@SpringBootTest`, `MockRestServiceServer`, Testcontainers | Postes 2 et 3 (superviseur, jetons) |
| Concurrence | `ExecutorService`, `CountDownLatch`, répétitions | Postes 1 et 2 (L3), poste 3 (L4) |
| Résilience (délais, pannes) | Resilience4j, WireMock ou arrêt de conteneurs | Poste 4 (avec L6) |
| Analyse : testé vs vérification formelle | Section du rapport | Tous |

**Rapport technique :** un fichier Markdown par lot dans `docs/rapport/`, assemblé en S8. Chaque section suit le même plan : architecture, protocole, choix d'implémentation, difficultés et solutions, résultats de tests.

**README :** prérequis, commande unique de lancement, ports et URL du tableau de bord. Il est mis à jour par chaque PR qui change la manière de lancer le projet.

**Points de vigilance :**

- Ne pas bloquer le démarrage de Spring avec la boucle infinie du philosophe : elle doit tourner dans un thread dédié.
- Tout état partagé doit être thread-safe, car un serveur web traite les requêtes en parallèle. C'est l'objet même de la partie 3.
- Pour L4, concevoir et valider le protocole sur papier avant de coder : c'est le lot qui déborde le plus facilement.
- Les failles de L2 sont un résultat attendu, il ne faut pas les corriger dans L2 : on les documente, puis on les corrige dans L3.
- L'énoncé demande que chacun sache expliquer et défendre le code. Les relectures croisées de PR servent aussi à ça : tout le monde doit comprendre L4, pas seulement le poste 3.
