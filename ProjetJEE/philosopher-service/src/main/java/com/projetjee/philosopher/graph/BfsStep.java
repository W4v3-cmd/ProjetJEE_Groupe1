package com.projetjee.philosopher.graph;

// Une étape du parcours en largeur : les nœuds de la frontière qui appartiennent à cette partition.
public record BfsStep(String partitionKey, int[] frontier) {
}
