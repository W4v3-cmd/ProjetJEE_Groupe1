package com.projetjee.philosopher.graph;

// Partition chargée une fois sur un Worker pour l'accessibilité : successors[i] = successeurs de nodes[i].
public record PartitionData(int[] nodes, int[][] successors) {
}
