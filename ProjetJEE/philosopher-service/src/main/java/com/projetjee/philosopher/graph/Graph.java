package com.projetjee.philosopher.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

// Graphe orienté G = (V, E) : nœuds numérotés de 0 à nodeCount - 1, arc i = (from[i] -> to[i]).
// On y met aussi les calculs séquentiels, qui servent de référence pour vérifier le calcul distribué.
public record Graph(int nodeCount, int[] from, int[] to) {

    public int edgeCount() {
        return from.length;
    }

    // Graphe aléatoire reproductible (même graine = même graphe), sans boucle sur un même nœud.
    public static Graph random(int nodeCount, int edgeCount, long seed) {
        Random random = new Random(seed);
        int[] from = new int[edgeCount];
        int[] to = new int[edgeCount];
        for (int i = 0; i < edgeCount; i++) {
            int u = random.nextInt(nodeCount);
            int v = random.nextInt(nodeCount - 1);
            from[i] = u;
            to[i] = v >= u ? v + 1 : v;   // v != u
        }
        return new Graph(nodeCount, from, to);
    }

    // Degré d'un nœud = nombre d'arcs qui le touchent (entrants + sortants).
    public int[] sequentialDegrees() {
        int[] degrees = new int[nodeCount];
        for (int i = 0; i < from.length; i++) {
            degrees[from[i]]++;
            degrees[to[i]]++;
        }
        return degrees;
    }

    // Successeurs de chaque nœud.
    public List<List<Integer>> outAdjacency() {
        List<List<Integer>> adjacency = new ArrayList<>(nodeCount);
        for (int v = 0; v < nodeCount; v++) {
            adjacency.add(new ArrayList<>());
        }
        for (int i = 0; i < from.length; i++) {
            adjacency.get(from[i]).add(to[i]);
        }
        return adjacency;
    }

    // Parcours en largeur classique : existe-t-il un chemin de source à target ?
    public boolean sequentialReachable(int source, int target) {
        List<List<Integer>> adjacency = outAdjacency();
        boolean[] visited = new boolean[nodeCount];
        Deque<Integer> queue = new ArrayDeque<>();
        visited[source] = true;
        queue.add(source);
        while (!queue.isEmpty()) {
            int v = queue.poll();
            if (v == target) {
                return true;
            }
            for (int w : adjacency.get(v)) {
                if (!visited[w]) {
                    visited[w] = true;
                    queue.add(w);
                }
            }
        }
        return false;
    }
}
