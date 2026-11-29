package com.projetjee.philosopher.graph;

// Tâche envoyée à un Worker : ses nœuds, et les arcs (from[i] -> to[i]) qui en touchent au moins un.
// workPerEdge simule un calcul plus coûteux par arc (0 = calcul réel du degré), pour les mesures de performance.
public record DegreeTask(String taskId, int[] nodes, int[] from, int[] to, int workPerEdge) {
}
