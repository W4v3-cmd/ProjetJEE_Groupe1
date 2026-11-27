package com.projetjee.integration;

import com.projetjee.philosopher.graph.DegreeTask;
import com.projetjee.philosopher.graph.DegreeWorker;
import com.projetjee.philosopher.graph.Graph;
import com.projetjee.philosopher.graph.GraphMaster;
import com.projetjee.philosopher.graph.HttpWorkerClient;
import com.projetjee.philosopher.graph.Partitioner;
import com.projetjee.philosopher.graph.WorkerClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Partie 5, mesures de performance. Long (quelques minutes) : désactivé par défaut. Pour le lancer :
//   ./mvnw verify -pl integration-tests -am -Dbenchmark=true -Dtest=GraphBenchmarkIT -Dsurefire.failIfNoSpecifiedTests=false
@EnabledIfSystemProperty(named = "benchmark", matches = "true")
class GraphBenchmarkIT {

    private static final int[] WORKERS = {1, 2, 4, 8};
    private static final int[] EDGES = {10_000, 100_000, 1_000_000};
    private static final int[] WORK_PER_EDGE = {0, 2_000, 20_000};   // 0 = vrai calcul du degré, sinon calcul simulé coûteux

    @Test
    void degreesBenchmark() {
        try (Cluster cluster = new Cluster()) {
            List<Integer> ports = cluster.startPhilosophers(8, "free", 0, 0, i -> List.of("philosopher.autostart=false"));
            System.out.println("| arcs | calcul par arc | Workers | séquentiel (ms) | distribué (ms) | accélération |");
            System.out.println("|---|---|---|---|---|---|");
            for (int work : WORK_PER_EDGE) {
                for (int edges : EDGES) {
                    if ((long) work * edges > 2_000_000_000L) {
                        continue;   // trop long avec le calcul simulé
                    }
                    Graph graph = Graph.random(edges / 5, edges, 42);
                    long sequential = median(() -> sequential(graph, work));
                    for (int w : WORKERS) {
                        List<WorkerClient> clients = new ArrayList<>();
                        for (int i = 0; i < w; i++) {
                            clients.add(new HttpWorkerClient("http://localhost:" + ports.get(i), Duration.ofMinutes(2)));
                        }
                        try (GraphMaster master = new GraphMaster(clients, 120_000)) {
                            int[] check = master.degrees(graph, w, work).degrees();   // échauffement + vérification
                            assertThat(check).isEqualTo(graph.sequentialDegrees());
                            long distributed = median(() -> master.degrees(graph, w, work).millis());
                            System.out.printf("| %,d | %d | %d | %d | %d | %.2f |%n",
                                    edges, work, w, sequential, distributed, (double) sequential / distributed);
                        }
                    }
                }
            }
        }
    }

    @Test
    void reachabilityBenchmark() {
        try (Cluster cluster = new Cluster()) {
            List<Integer> ports = cluster.startPhilosophers(8, "free", 0, 0, i -> List.of("philosopher.autostart=false"));
            Graph graph = Graph.random(200_000, 1_000_000, 42);
            int target = graph.nodeCount() - 1;
            long sequential = median(() -> {
                long start = System.nanoTime();
                graph.sequentialReachable(0, target);
                return (System.nanoTime() - start) / 1_000_000;
            });
            System.out.println("| Workers | séquentiel (ms) | distribué (ms) | niveaux du parcours |");
            System.out.println("|---|---|---|---|");
            for (int w : WORKERS) {
                List<WorkerClient> clients = new ArrayList<>();
                for (int i = 0; i < w; i++) {
                    clients.add(new HttpWorkerClient("http://localhost:" + ports.get(i), Duration.ofMinutes(2)));
                }
                try (GraphMaster master = new GraphMaster(clients, 120_000)) {
                    GraphMaster.ReachReport report = master.reachable(graph, 0, target);
                    assertThat(report.reachable()).isEqualTo(graph.sequentialReachable(0, target));
                    long distributed = median(() -> master.reachable(graph, 0, target).millis());
                    System.out.printf("| %d | %d | %d | %d |%n", w, sequential, distributed, report.levels());
                }
            }
        }
    }

    // Même travail que les Workers, mais en une seule tâche, sans réseau.
    private static long sequential(Graph graph, int work) {
        DegreeTask whole = Partitioner.degreeTasks(graph, 1, "seq", work).get(0);
        long start = System.nanoTime();
        new DegreeWorker().degrees(whole);
        return (System.nanoTime() - start) / 1_000_000;
    }

    private static long median(java.util.function.LongSupplier run) {
        run.getAsLong();   // échauffement de la JVM
        long[] times = {run.getAsLong(), run.getAsLong(), run.getAsLong()};
        Arrays.sort(times);
        return Math.max(times[1], 1);
    }
}
