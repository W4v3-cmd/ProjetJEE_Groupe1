package com.projetjee.philosopher.graph;

// Réponse d'un Worker : degrees[i] est le degré de nodes[i].
public record DegreeResult(String taskId, int[] nodes, int[] degrees) {
}
