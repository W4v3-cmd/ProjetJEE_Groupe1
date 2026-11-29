package com.projetjee.philosopher.graph;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Ce que fait un Worker. Sans état pour le degré ; pour l'accessibilité, il garde en mémoire les partitions chargées.
public class DegreeWorker {

    private final Map<String, Map<Integer, int[]>> partitions = new ConcurrentHashMap<>();

    public DegreeResult degrees(DegreeTask task) {
        Map<Integer, Integer> index = new HashMap<>();
        for (int i = 0; i < task.nodes().length; i++) {
            index.put(task.nodes()[i], i);
        }
        int[] degrees = new int[task.nodes().length];
        long sink = 0;
        for (int i = 0; i < task.from().length; i++) {
            // On ne compte que les extrémités qui nous appartiennent : un arc partagé avec une autre partition
            // n'est compté qu'une fois pour chacun de ses deux nœuds.
            Integer u = index.get(task.from()[i]);
            Integer v = index.get(task.to()[i]);
            if (u != null) {
                degrees[u]++;
            }
            if (v != null) {
                degrees[v]++;
            }
            for (int k = 0; k < task.workPerEdge(); k++) {   // calcul simulé (mesures de performance)
                sink += (k ^ i) * 31L;
            }
        }
        if (sink == 42) {
            System.out.print("");   // empêche la JVM de supprimer la boucle de calcul simulé
        }
        return new DegreeResult(task.taskId(), task.nodes(), degrees);
    }

    public void load(String partitionKey, PartitionData data) {
        Map<Integer, int[]> successors = new HashMap<>();
        for (int i = 0; i < data.nodes().length; i++) {
            successors.put(data.nodes()[i], data.successors()[i]);
        }
        partitions.put(partitionKey, successors);
    }

    // Renvoie les successeurs des nœuds de la frontière, ou null si la partition n'est pas chargée ici.
    public int[] bfsStep(BfsStep step) {
        Map<Integer, int[]> successors = partitions.get(step.partitionKey());
        if (successors == null) {
            return null;
        }
        return java.util.Arrays.stream(step.frontier())
                .flatMap(v -> java.util.Arrays.stream(successors.getOrDefault(v, new int[0])))
                .distinct()
                .toArray();
    }
}
