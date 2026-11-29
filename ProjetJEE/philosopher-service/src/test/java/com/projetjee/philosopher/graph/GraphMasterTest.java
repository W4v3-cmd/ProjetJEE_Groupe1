package com.projetjee.philosopher.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GraphMasterTest {

    private final List<LocalWorker> workers = new ArrayList<>();
    private GraphMaster master;

    private GraphMaster master(int workerCount, long timeoutMs) {
        for (int i = 0; i < workerCount; i++) {
            workers.add(new LocalWorker("W" + i));
        }
        master = new GraphMaster(new ArrayList<>(workers), timeoutMs);
        return master;
    }

    @AfterEach
    void close() {
        master.close();
    }

    @Test
    void distributedDegreesEqualSequentialDegrees() {
        Graph graph = Graph.random(2000, 20000, 1);

        GraphMaster.DegreeReport report = master(3, 2000).degrees(graph, 6, 0);

        assertThat(report.degrees()).isEqualTo(graph.sequentialDegrees());
        assertThat(report.reassignments()).isZero();
    }

    // Worker indisponible : ses tâches sont confiées aux autres, le résultat reste exact.
    @Test
    void tasksOfADeadWorkerAreReassigned() {
        Graph graph = Graph.random(2000, 20000, 2);
        master(3, 2000);
        workers.get(1).failAfterCalls = 0;

        GraphMaster.DegreeReport report = master.degrees(graph, 6, 0);

        assertThat(report.degrees()).isEqualTo(graph.sequentialDegrees());
        assertThat(report.reassignments()).isEqualTo(2);   // les 2 tâches du Worker 1
    }

    // Worker qui répond trop tard : la tâche est relancée ailleurs, et sa réponse tardive est ignorée.
    @Test
    void lateResultIsIgnoredAndCountedOnce() throws InterruptedException {
        Graph graph = Graph.random(2000, 20000, 3);
        master(3, 200);
        workers.get(0).delayMs = 600;

        GraphMaster.DegreeReport report = master.degrees(graph, 3, 0);

        assertThat(report.degrees()).isEqualTo(graph.sequentialDegrees());
        assertThat(report.reassignments()).isPositive();
    }

    @Test
    void allWorkersDeadFailsInsteadOfReturningAWrongResult() {
        Graph graph = Graph.random(100, 500, 4);
        master(2, 500);
        workers.forEach(w -> w.failAfterCalls = 0);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> master.degrees(graph, 2, 0))
                .hasMessageContaining("aucun Worker");
    }

    @Test
    void distributedReachabilityMatchesSequentialBfs() {
        master(4, 2000);
        for (long seed = 1; seed <= 5; seed++) {
            Graph graph = Graph.random(3000, 4000, seed);   // peu d'arcs : beaucoup de paires non accessibles
            for (int[] pair : new int[][]{{0, 1}, {5, 2999}, {17, 42}, {100, 100}}) {
                boolean expected = graph.sequentialReachable(pair[0], pair[1]);
                assertThat(master.reachable(graph, pair[0], pair[1]).reachable())
                        .as("graine %d, %d -> %d", seed, pair[0], pair[1])
                        .isEqualTo(expected);
            }
        }
    }

    // Un Worker tombe en plein parcours : sa partition est rechargée ailleurs et l'étape rejouée.
    @Test
    void reachabilitySurvivesAWorkerCrashDuringTheSearch() {
        Graph graph = Graph.random(3000, 9000, 9);
        master(3, 2000);
        workers.get(2).failAfterCalls = 3;   // chargement + 2 étapes, puis panne

        GraphMaster.ReachReport report = master.reachable(graph, 0, 2999);

        assertThat(report.reachable()).isEqualTo(graph.sequentialReachable(0, 2999));
        assertThat(report.reassignments()).isPositive();
    }
}
