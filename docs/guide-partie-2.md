# Guide de la partie 2 : philosophes sous la supervision d'un superviseur

J'ai découpé la partie 2 en petites étapes. Faites-les dans l'ordre, et à la fin de chacune il y a un moyen de vérifier que ça marche avant de passer à la suite.

## Ce que demande l'énoncé

- Quand un philosophe a faim, il demande au `supervisor-service` si une fourchette est disponible.
- Si c'est le cas, il demande cette fourchette. Une fois qu'il l'a, il redemande au superviseur pour la deuxième.
- Le superviseur ne fait aucun contrôle global : il ne décide pas si le philosophe peut manger, et il ne vérifie pas qu'il a déjà l'autre fourchette. Il fait seulement deux choses :
  - donner une fourchette quand elle est libre ;
  - la reprendre quand un philosophe la rend.
- Il faut coder une version naïve, puis montrer ses failles avec des tests.

Dans cette partie, les bugs sont donc ce qu'on veut obtenir. On ne corrige rien : on code la version naïve, on prouve ses failles avec des tests, et on les note pour le rapport. Les corrections, c'est pour la partie 3 (les verrous).

## Vue d'ensemble

```
                      GET  /forks/{id}           (disponible ?)
philosopher-service ─ POST /forks/{id}/acquire ─► supervisor-service (port 8090)
   (N instances)      POST /forks/{id}/release        état des N fourchettes
        │
        └─ POST /events ─► monitor-service (port 8080, inchangé)
```

Il y a N philosophes autour d'une table ronde et N fourchettes. On les numérote comme ça :

```
fourchette gauche du philosophe i = i
fourchette droite du philosophe i = (i + 1) % N
```

Avec N = 5 : P0 utilise F0 et F1, P1 utilise F1 et F2, …, et P4 utilise F4 et F0.

## Comment se répartir à deux

Le contrat d'API est déjà écrit dans [`docs/api.md`](api.md#supervisor-service), donc on peut bosser en parallèle sans attendre l'autre.

| Personne | Étapes | Module |
|---|---|---|
| Côté superviseur | 1, 2, 3, 7 (tests des failles du superviseur) | `supervisor-service` (nouveau) |
| Côté philosophe | 4, 5, 6, 8 | `philosopher-service`, `run.sh` |
| Les deux ensemble | 9 (rapport), 10 (PR) | `docs/` |

## Étape 0 : préparer sa branche

On part toujours de `main` à jour, et on vérifie que tout compile avant de toucher quoi que ce soit.

```bash
git checkout main
git pull
git checkout -b feature/L2-superviseur        # ou feature/L2-philosophe
cd ProjetJEE
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS ; Java 21 obligatoire
./mvnw verify                                  # doit afficher BUILD SUCCESS avant de commencer
```

## Étape 1 : créer le module `supervisor-service`

Le plus simple est de copier `monitor-service` et d'adapter.

1. Copier `pom.xml`, `SupervisorApplication.java`, `application.properties` et `SupervisorApplicationTests.java` en suivant la structure de `monitor-service`.
2. Dans le `pom.xml`, mettre `artifactId` à `supervisor-service` et garder `common`, `spring-boot-starter-webmvc`, `spring-boot-starter-actuator`, `devtools` et les dépendances de test. On ne met pas Thymeleaf, le superviseur n'a pas de page web.
3. Ajouter `<module>supervisor-service</module>` dans le pom parent (`ProjetJEE/pom.xml`).
4. Le package Java est `com.projetjee.supervisor`.
5. Dans `application.properties` :
   ```properties
   spring.application.name=supervisor-service
   server.port=8090
   # Nombre de fourchettes = nombre de philosophes
   forks.count=5
   ```

Pour vérifier : `./mvnw verify` passe, et une fois le service lancé, `curl localhost:8090/actuator/health` répond `UP`.

## Étape 2 : l'état des fourchettes avec `ForkTable`

`ForkTable` est un `@Service` qui retient qui tient chaque fourchette.

```java
@Service
public class ForkTable {

    private final Integer[] holders;   // holders[f] = id du philosophe qui tient F f, ou null si libre

    public ForkTable(@Value("${forks.count}") int count) { ... }

    public boolean isAvailable(int forkId) { ... }

    // NAÏF (volontaire) : pas de synchronized. Deux threads peuvent passer le "if" en même temps.
    public boolean acquire(int forkId, int philosopherId) {
        if (holders[forkId] == null) {
            holders[forkId] = philosopherId;
            return true;
        }
        return false;
    }

    // NAÏF (volontaire) : on ne vérifie pas que c'est bien le détenteur qui rend la fourchette.
    public void release(int forkId, int philosopherId) {
        holders[forkId] = null;
    }

    public Integer holder(int forkId) { ... }
    public int count() { ... }
}
```

Quelques règles :
- Pas de `synchronized`, pas de `ConcurrentHashMap`, pas de verrou. Si on protège le code ici, les failles disparaissent et on n'a plus rien à montrer.
- Mettre un commentaire `// NAÏF (volontaire)` à chaque endroit dangereux. Ça servira pour le rapport et pour la soutenance.
- Un `forkId` qui n'est pas entre `0` et `N-1` doit lever une exception, qu'on transformera en `404` à l'étape 3.

Pour vérifier, écrire quelques tests simples dans `ForkTableTest` : une fourchette neuve est libre, `acquire` sur une fourchette libre renvoie `true`, `acquire` sur une fourchette prise renvoie `false`, et après `release` elle redevient libre.

## Étape 3 : les routes HTTP avec `ForkController`

Il faut suivre exactement le contrat de [`docs/api.md`](api.md#supervisor-service), sinon le côté philosophe ne pourra pas parler au superviseur.

| Route | Réponse |
|---|---|
| `GET /forks` | état de toutes les fourchettes |
| `GET /forks/{id}` | `{"forkId": 1, "available": true, "holder": null}` |
| `POST /forks/{id}/acquire?philosopherId=2` | `200` si attribuée, `409` si déjà prise |
| `POST /forks/{id}/release?philosopherId=2` | `200` dans tous les cas (naïf) |
| `id` inexistant | `404` |

Pour la réponse JSON, créer un `record ForkStatus(int forkId, boolean available, Integer holder)` dans `common`, puisque le philosophe en aura besoin lui aussi.

Pour vérifier, écrire un `ForkControllerTest` avec `@WebMvcTest` et un `ForkTable` mocké, sur le même modèle que `EventControllerTest`. Ensuite, tester à la main :
```bash
curl localhost:8090/forks/1
curl -X POST "localhost:8090/forks/1/acquire?philosopherId=0"   # 200
curl -X POST "localhost:8090/forks/1/acquire?philosopherId=1"   # 409
```

## Étape 4 : `SupervisorClient` côté philosophe

Dans `philosopher-service`, on fait une classe qui appelle le superviseur, comme `MonitorClient` appelle le moniteur :

```java
@Component
public class SupervisorClient {
    public SupervisorClient(@Value("${supervisor.url}") String url) { ... }

    public boolean isAvailable(int forkId) { ... }                     // GET /forks/{id}
    public boolean acquire(int forkId, int philosopherId) { ... }      // true si 200, false si 409
    public void release(int forkId, int philosopherId) { ... }
}
```

Il faut aussi ajouter ces propriétés dans le `application.properties` du philosophe :
```properties
supervisor.url=http://localhost:8090
philosopher.count=5
# free = partie 1 (pas de fourchettes), supervised = partie 2
philosopher.mode=free
```

Pour vérifier : un test avec `MockRestServiceServer`, ou des appels à la main avec le superviseur lancé.

## Étape 5 : brancher les fourchettes dans `Philosopher`

Attention à ne pas casser la partie 1, qui doit toujours marcher. Pour ça, on ajoute une petite interface : le philosophe sait qu'il doit prendre puis rendre ses fourchettes, mais pas comment.

```java
public interface Forks {
    void take() throws InterruptedException;   // bloque jusqu'à avoir les 2 fourchettes
    void putDown();                            // rend les 2 fourchettes
}
```

On en fait deux versions :
- `NoForks` pour la partie 1 : `take()` et `putDown()` ne font rien.
- `SupervisedForks` pour la partie 2 :
  ```java
  public void take() throws InterruptedException {
      waitAndAcquire(left);     // d'abord la gauche...
      waitAndAcquire(right);    // ...puis la droite, en GARDANT la gauche (naïf : source d'interblocage)
  }

  private void waitAndAcquire(int forkId) throws InterruptedException {
      while (true) {
          if (supervisor.isAvailable(forkId) && supervisor.acquire(forkId, id)) {   // "disponible ?" puis "je prends"
              return;
          }
          Thread.sleep(100);    // on réessaie un peu plus tard
      }
  }

  public void putDown() {
      supervisor.release(left, id);
      supervisor.release(right, id);
  }
  ```

Le cycle de `Philosopher` change juste de deux lignes :
```java
void cycle() throws InterruptedException {
    pause();                  // penser
    emit(EventType.HUNGRY);
    forks.take();             // NOUVEAU : attendre les deux fourchettes
    emit(EventType.EATING);
    pause();                  // manger
    emit(EventType.DONE);
    forks.putDown();          // NOUVEAU : après DONE, pour que EATING -> DONE reste dans la période où il tient ses fourchettes
}
```

Dans `PhilosopherConfig`, on crée le bon `Forks` en fonction de `philosopher.mode` (`NoForks` pour `free`, `SupervisedForks` pour `supervised`), et on le passe au constructeur de `Philosopher`.

Pour vérifier :
- les tests de `PhilosopherTest` passent toujours, avec `NoForks` ou un `Forks` mocké ;
- un nouveau test, avec un `Forks` mocké et `Mockito.inOrder`, vérifie que `cycle()` appelle `take()` après HUNGRY et avant EATING, et `putDown()` après DONE.

## Étape 6 : mettre à jour `run.sh`

On ajoute un deuxième argument pour choisir le mode :
```bash
./run.sh 5            # partie 1 (comme avant)
./run.sh 5 supervised # partie 2 : lance aussi le superviseur
```
En mode `supervised`, le script lance aussi `supervisor-service` avec `--forks.count=N`, et ajoute `--philosopher.mode=supervised --philosopher.count=N` à chaque philosophe.

Pour vérifier : lancer `./mvnw package && ./run.sh 5 supervised`, puis ouvrir http://localhost:8080. Contrairement à la partie 1, on doit maintenant voir des « [X] A faim », parce que les philosophes attendent leurs fourchettes.

## Étape 7 : les tests qui prouvent les failles

C'est l'étape la plus importante de la partie 2, parce que c'est ce que l'énoncé demande de rendre. Chaque test ci-dessous réussit quand la faille se produit. Donnez-leur un nom clair, par exemple `naive_allTakeLeftFork_deadlock()`. En partie 3, on reprendra les mêmes scénarios pour vérifier que les corrections marchent.

| # | Faille | Scénario du test | Ce que le test vérifie | Où |
|---|---|---|---|---|
| 1 | Interblocage | N threads (un par philosophe) prennent tous leur fourchette gauche (un `CountDownLatch` les fait démarrer ensemble et attendre que tous aient la gauche), puis essaient la droite pendant 2 s | aucun philosophe n'obtient sa droite, tout le monde attend pour toujours | `ForkTableTest` (sans HTTP) |
| 2 | Double attribution (course entre « disponible ? » et « je prends ») | 2 threads appellent `acquire(0, …)` sur la même fourchette libre, en même temps ; répéter 10 000 fois | au moins une fois, les deux reçoivent `true` | `ForkTableTest` |
| 3 | Libération par un non-détenteur | P0 prend F1 ; P3 appelle `release(1, 3)` ; P1 appelle `acquire(1, 1)` | `release` est accepté, puis P1 obtient F1 alors que P0 la tient toujours | `ForkTableTest` et `ForkControllerTest` (HTTP 200) |
| 4 | Aucun contrôle de cohérence | P2 prend F4 (qui n'est pas à lui) ; P2 reprend F2 deux fois | le superviseur accepte tout | `ForkTableTest` |
| 5 | Superviseur indisponible | superviseur éteint, un philosophe a faim | le philosophe reste bloqué dans `take()` sans erreur visible | `SupervisedForksTest` (client mocké qui lance une exception) |

Quelques conseils pour les tests de concurrence (1 et 2) :
- Utiliser `ExecutorService` et `CountDownLatch`, comme dans `EventStoreTest.concurrentAddsLoseNoEvent`.
- La faille 2 n'arrive pas à chaque fois, c'est une course entre deux threads. On répète donc l'expérience en boucle et on vérifie qu'elle arrive au moins une fois. Si elle est trop rare, on peut ajouter un `Thread.sleep(1)` dans le test avec une sous-classe, mais jamais dans le code du superviseur.
- Toujours mettre un délai maximum (`awaitTermination`, `assertTimeoutPreemptively`). Sans ça, un test d'interblocage bloque `./mvnw verify` pour toujours.

Pour vérifier : les 5 tests passent, et chacun montre sa faille.

## Étape 8 : voir l'interblocage en vrai

Avec des durées très courtes, l'interblocage arrive en quelques secondes :
```bash
./run.sh 5 supervised
# dans run.sh ou en ligne de commande pour chaque philosophe :
#   --philosopher.min-duration-ms=0 --philosopher.max-duration-ms=20
```
On voit alors tous les philosophes bloqués en « [X] A faim » sur le tableau de bord, et `curl localhost:8090/forks` montre que chaque fourchette est tenue par un philosophe différent.

Pensez à faire une capture d'écran du tableau de bord et à copier la sortie de `curl localhost:8090/forks`. On les mettra dans le rapport.

## Étape 9 : la partie du rapport

On crée `docs/rapport/partie-2.md`, avec :

1. L'architecture : le schéma de ce guide et le contrat de `docs/api.md`.
2. Un tableau des failles, par exemple :

| Faille | Test qui la prouve | Trace / capture | Cause | Correction prévue (partie 3) |
|---|---|---|---|---|
| Interblocage | `naive_allTakeLeftFork_deadlock` | capture tableau de bord | chacun garde la gauche en attendant la droite | demander les 2 fourchettes d'un coup, de façon atomique |
| Double attribution | … | … | « vérifier puis prendre » n'est pas atomique | section critique (`synchronized` / `ReentrantLock`) |
| … | | | | |

3. Ce qu'on n'arrive pas à tester facilement. La famine, par exemple (un philosophe qui n'arrive jamais à manger), peut arriver, mais c'est rare et ça ne se reproduit pas à coup sûr. Mieux vaut l'expliquer que d'essayer de la tester.

## Étape 10 : la Pull Request

```bash
./mvnw verify                # tout doit passer
git add ...
git commit -m "Ajoute le supervisor-service naïf"
git push -u origin feature/L2-superviseur
gh pr create --base main     # ou depuis le site GitHub
```

Chacun fait sa PR (côté superviseur, côté philosophe) et c'est l'autre qui la relit. Une fois fusionnée, on coche les tâches de L2 dans `docs/feuille-de-route.md`.

## Quand peut-on dire que c'est fini ?

- [ ] `supervisor-service` respecte le contrat de `docs/api.md`
- [ ] `./run.sh 5` (partie 1) marche toujours
- [ ] `./run.sh 5 supervised` montre des philosophes qui attendent leurs fourchettes
- [ ] Les 5 failles sont prouvées par des tests, et `./mvnw verify` passe
- [ ] On a vu l'interblocage en vrai et on a la capture
- [ ] `docs/rapport/partie-2.md` est rédigé
