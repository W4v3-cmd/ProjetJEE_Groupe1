package com.projetjee.philosopher.graph;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DegreeWorkerTest {

    private final DegreeWorker worker = new DegreeWorker();

    // Le Worker possède les nœuds 0 et 2. L'arc 1 -> 2 relie sa partition à une autre :
    // il ne compte que l'extrémité 2, l'autre Worker comptera le nœud 1.
    @Test
    void countsOnlyTheEndpointsItOwns() {
        DegreeTask task = new DegreeTask("t", new int[]{0, 2}, new int[]{0, 1}, new int[]{2, 2}, 0);

        DegreeResult result = worker.degrees(task);

        assertThat(result.nodes()).containsExactly(0, 2);
        assertThat(result.degrees()).containsExactly(1, 2);
    }

    @Test
    void bfsStepReturnsSuccessorsOfTheFrontier() {
        worker.load("p", new PartitionData(new int[]{0, 2}, new int[][]{{1, 3}, {3, 4}}));

        assertThat(worker.bfsStep(new BfsStep("p", new int[]{0, 2}))).containsExactlyInAnyOrder(1, 3, 4);
    }

    @Test
    void unknownPartitionAnswersNull() {
        assertThat(worker.bfsStep(new BfsStep("absente", new int[]{0}))).isNull();
    }
}
