package com.projetjee.philosopher.graph;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PartitionerTest {

    private final Graph graph = Graph.random(500, 3000, 3);

    @Test
    void everyNodeBelongsToExactlyOnePartition() {
        List<DegreeTask> tasks = Partitioner.degreeTasks(graph, 4, "t", 0);

        int[] counts = new int[graph.nodeCount()];
        tasks.forEach(t -> Arrays.stream(t.nodes()).forEach(v -> counts[v]++));
        assertThat(counts).containsOnly(1);
    }

    // Un arc dont les deux extrémités sont dans la même partition est envoyé une fois, sinon deux fois.
    @Test
    void crossPartitionEdgesAreSentToBothPartitions() {
        int partitions = 4;
        List<DegreeTask> tasks = Partitioner.degreeTasks(graph, partitions, "t", 0);

        long expected = 0;
        for (int i = 0; i < graph.edgeCount(); i++) {
            boolean cross = Partitioner.owner(graph.from()[i], partitions) != Partitioner.owner(graph.to()[i], partitions);
            expected += cross ? 2 : 1;
        }
        assertThat(tasks.stream().mapToLong(t -> t.from().length).sum()).isEqualTo(expected);
    }

    // Pas de double comptage : en additionnant les résultats de toutes les partitions, on retrouve le calcul séquentiel.
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 7, 16})
    void workersResultsRebuildTheSequentialDegrees(int partitions) {
        DegreeWorker worker = new DegreeWorker();
        int[] degrees = new int[graph.nodeCount()];
        for (DegreeTask task : Partitioner.degreeTasks(graph, partitions, "t", 0)) {
            DegreeResult result = worker.degrees(task);
            for (int i = 0; i < result.nodes().length; i++) {
                degrees[result.nodes()[i]] += result.degrees()[i];
            }
        }
        assertThat(degrees).isEqualTo(graph.sequentialDegrees());
    }
}
