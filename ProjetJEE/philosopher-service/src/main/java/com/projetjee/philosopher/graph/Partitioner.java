package com.projetjee.philosopher.graph;

import java.util.ArrayList;
import java.util.List;

// Partitionnement par nœud : le nœud n appartient à la partition n % partitions.
// Chaque partition reçoit ses nœuds et les arcs qui touchent au moins un de ses nœuds.
// Un arc entre deux partitions est donc envoyé aux deux, mais chacune ne compte que son extrémité à elle :
// chaque degré est calculé par une seule partition, il n'y a pas de double comptage.
public final class Partitioner {

    private Partitioner() {
    }

    public static int owner(int node, int partitions) {
        return node % partitions;
    }

    public static List<DegreeTask> degreeTasks(Graph graph, int partitions, String jobId, int workPerEdge) {
        List<List<Integer>> nodes = new ArrayList<>();
        List<IntList> from = new ArrayList<>();
        List<IntList> to = new ArrayList<>();
        for (int p = 0; p < partitions; p++) {
            nodes.add(new ArrayList<>());
            from.add(new IntList());
            to.add(new IntList());
        }
        for (int v = 0; v < graph.nodeCount(); v++) {
            nodes.get(owner(v, partitions)).add(v);
        }
        for (int i = 0; i < graph.edgeCount(); i++) {
            int u = graph.from()[i];
            int v = graph.to()[i];
            int pu = owner(u, partitions);
            int pv = owner(v, partitions);
            from.get(pu).add(u);
            to.get(pu).add(v);
            if (pv != pu) {               // arc entre deux partitions : envoyé aussi à l'autre
                from.get(pv).add(u);
                to.get(pv).add(v);
            }
        }
        List<DegreeTask> tasks = new ArrayList<>();
        for (int p = 0; p < partitions; p++) {
            tasks.add(new DegreeTask(jobId + "-" + p, nodes.get(p).stream().mapToInt(Integer::intValue).toArray(),
                    from.get(p).toArray(), to.get(p).toArray(), workPerEdge));
        }
        return tasks;
    }

    // Pour l'accessibilité : chaque partition reçoit ses nœuds et leurs successeurs.
    public static List<PartitionData> adjacencyPartitions(Graph graph, int partitions) {
        List<List<Integer>> adjacency = graph.outAdjacency();
        List<List<Integer>> nodes = new ArrayList<>();
        List<List<int[]>> successors = new ArrayList<>();
        for (int p = 0; p < partitions; p++) {
            nodes.add(new ArrayList<>());
            successors.add(new ArrayList<>());
        }
        for (int v = 0; v < graph.nodeCount(); v++) {
            int p = owner(v, partitions);
            nodes.get(p).add(v);
            successors.get(p).add(adjacency.get(v).stream().mapToInt(Integer::intValue).toArray());
        }
        List<PartitionData> result = new ArrayList<>();
        for (int p = 0; p < partitions; p++) {
            result.add(new PartitionData(nodes.get(p).stream().mapToInt(Integer::intValue).toArray(),
                    successors.get(p).toArray(int[][]::new)));
        }
        return result;
    }

    // Petite liste d'int sans "boxing", pour les gros graphes.
    static final class IntList {
        private int[] values = new int[16];
        private int size;

        void add(int value) {
            if (size == values.length) {
                values = java.util.Arrays.copyOf(values, size * 2);
            }
            values[size++] = value;
        }

        int[] toArray() {
            return java.util.Arrays.copyOf(values, size);
        }
    }
}
