package com.projetjee.philosopher.graph;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class GraphTest {

    // 0 -> 1 -> 2,  3 isolé
    private final Graph small = new Graph(4, new int[]{0, 1}, new int[]{1, 2});

    @Test
    void sequentialDegreesCountInAndOutEdges() {
        assertThat(small.sequentialDegrees()).containsExactly(1, 2, 1, 0);
    }

    @Test
    void reachabilityFollowsEdgeDirection() {
        assertThat(small.sequentialReachable(0, 2)).isTrue();
        assertThat(small.sequentialReachable(2, 0)).isFalse();
        assertThat(small.sequentialReachable(0, 3)).isFalse();
        assertThat(small.sequentialReachable(3, 3)).isTrue();   // chemin de longueur 0
    }

    @Test
    void randomGraphIsReproducibleAndHasNoSelfLoop() {
        Graph a = Graph.random(100, 1000, 7);
        Graph b = Graph.random(100, 1000, 7);

        assertThat(a.from()).isEqualTo(b.from());
        assertThat(a.to()).isEqualTo(b.to());
        for (int i = 0; i < a.edgeCount(); i++) {
            assertThat(a.from()[i]).isNotEqualTo(a.to()[i]);
        }
        assertThat(Arrays.stream(a.sequentialDegrees()).sum()).isEqualTo(2 * 1000);
    }
}
