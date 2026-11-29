package com.projetjee.philosopher.graph;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

// Le Master : découpe le graphe, envoie les tâches aux Workers, relance celles qui échouent ou tardent,
// puis rassemble les résultats partiels.
public class GraphMaster implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(GraphMaster.class);

    public record DegreeReport(int[] degrees, int tasks, int reassignments, int duplicatesIgnored, long millis) {
    }

    public record ReachReport(boolean reachable, int levels, int reassignments, long millis) {
    }

    private final List<WorkerClient> workers;
    private final long taskTimeoutMs;
    private final ExecutorService calls = Executors.newCachedThreadPool();
    private final AtomicLong jobs = new AtomicLong();

    public GraphMaster(List<WorkerClient> workers, long taskTimeoutMs) {
        if (workers.isEmpty()) {
            throw new IllegalArgumentException("il faut au moins un Worker");
        }
        this.workers = List.copyOf(workers);
        this.taskTimeoutMs = taskTimeoutMs;
    }

    public int workerCount() {
        return workers.size();
    }

    // ---------- Degré de chaque nœud ----------

    public DegreeReport degrees(Graph graph, int partitions, int workPerEdge) {
        long start = System.nanoTime();
        List<DegreeTask> tasks = Partitioner.degreeTasks(graph, partitions, "deg" + jobs.incrementAndGet(), workPerEdge);
        Map<String, DegreeResult> results = new ConcurrentHashMap<>();
        AtomicInteger reassignments = new AtomicInteger();
        AtomicInteger duplicates = new AtomicInteger();

        List<CompletableFuture<Void>> running = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            DegreeTask task = tasks.get(i);
            int firstWorker = i % workers.size();
            running.add(CompletableFuture.runAsync(() -> runTask(task, firstWorker, results, reassignments, duplicates), calls));
        }
        running.forEach(CompletableFuture::join);

        int[] degrees = merge(graph.nodeCount(), results);
        long millis = (System.nanoTime() - start) / 1_000_000;
        return new DegreeReport(degrees, tasks.size(), reassignments.get(), duplicates.get(), millis);
    }

    // Essaie la tâche sur un Worker ; en cas de panne ou de dépassement du délai, la confie au suivant.
    private void runTask(DegreeTask task, int firstWorker, Map<String, DegreeResult> results,
                         AtomicInteger reassignments, AtomicInteger duplicates) {
        for (int attempt = 0; attempt < workers.size() * 3; attempt++) {
            if (results.containsKey(task.taskId())) {
                return;   // une réponse tardive d'un essai précédent est arrivée entre-temps
            }
            WorkerClient worker = workers.get((firstWorker + attempt) % workers.size());
            CompletableFuture<DegreeResult> call = CompletableFuture.supplyAsync(() -> worker.degrees(task), calls);
            try {
                record(results, call.get(taskTimeoutMs, TimeUnit.MILLISECONDS), duplicates);
                return;
            } catch (TimeoutException e) {
                // Worker trop lent : on n'attend plus, mais si sa réponse arrive quand même, elle ne comptera qu'une fois.
                call.thenAccept(late -> record(results, late, duplicates));
                log.warn("Tâche {} trop lente sur {}, réattribuée", task.taskId(), worker.name());
            } catch (ExecutionException e) {
                log.warn("Tâche {} en échec sur {} ({}), réattribuée", task.taskId(), worker.name(), e.getCause().getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            reassignments.incrementAndGet();
        }
        throw new IllegalStateException("Tâche " + task.taskId() + " impossible : aucun Worker n'a répondu");
    }

    // Une seule réponse est retenue par tâche (idempotence) : les suivantes sont ignorées.
    private static void record(Map<String, DegreeResult> results, DegreeResult result, AtomicInteger duplicates) {
        if (results.putIfAbsent(result.taskId(), result) != null) {
            duplicates.incrementAndGet();
        }
    }

    // Les partitions sont disjointes : chaque nœud doit recevoir son degré exactement une fois.
    private static int[] merge(int nodeCount, Map<String, DegreeResult> results) {
        int[] degrees = new int[nodeCount];
        boolean[] seen = new boolean[nodeCount];
        for (DegreeResult result : results.values()) {
            for (int i = 0; i < result.nodes().length; i++) {
                int node = result.nodes()[i];
                if (seen[node]) {
                    throw new IllegalStateException("Degré du nœud " + node + " reçu deux fois");
                }
                seen[node] = true;
                degrees[node] = result.degrees()[i];
            }
        }
        for (int node = 0; node < nodeCount; node++) {
            if (!seen[node]) {
                throw new IllegalStateException("Degré du nœud " + node + " manquant");
            }
        }
        return degrees;
    }

    // ---------- Accessibilité : parcours en largeur niveau par niveau ----------

    // Chaque Worker garde une partition (ses nœuds et leurs successeurs). À chaque niveau, le Master envoie
    // à chaque partition les nœuds de la frontière qui lui appartiennent, en parallèle, et fusionne les successeurs.
    public ReachReport reachable(Graph graph, int source, int target) {
        long start = System.nanoTime();
        String job = "bfs" + jobs.incrementAndGet();
        int partitions = workers.size();
        List<PartitionData> data = Partitioner.adjacencyPartitions(graph, partitions);
        int[] assignment = new int[partitions];          // partition p -> Worker qui la garde
        AtomicInteger reassignments = new AtomicInteger();
        for (int p = 0; p < partitions; p++) {
            assignment[p] = p;
            loadWithFailover(job, p, data.get(p), assignment, reassignments);
        }

        boolean[] visited = new boolean[graph.nodeCount()];
        visited[source] = true;
        int[] frontier = {source};
        int levels = 0;
        while (frontier.length > 0 && !visited[target]) {
            List<List<Integer>> byPartition = new ArrayList<>();
            for (int p = 0; p < partitions; p++) {
                byPartition.add(new ArrayList<>());
            }
            for (int v : frontier) {
                byPartition.get(Partitioner.owner(v, partitions)).add(v);
            }
            List<CompletableFuture<int[]>> steps = new ArrayList<>();
            for (int p = 0; p < partitions; p++) {
                int[] part = byPartition.get(p).stream().mapToInt(Integer::intValue).toArray();
                if (part.length > 0) {
                    int partition = p;
                    steps.add(CompletableFuture.supplyAsync(
                            () -> stepWithFailover(job, partition, part, data.get(partition), assignment, reassignments), calls));
                }
            }
            List<Integer> next = new ArrayList<>();
            for (CompletableFuture<int[]> step : steps) {
                for (int w : step.join()) {
                    if (!visited[w]) {
                        visited[w] = true;
                        next.add(w);
                    }
                }
            }
            frontier = next.stream().mapToInt(Integer::intValue).toArray();
            levels++;
        }
        long millis = (System.nanoTime() - start) / 1_000_000;
        return new ReachReport(visited[target], levels, reassignments.get(), millis);
    }

    private void loadWithFailover(String job, int p, PartitionData data, int[] assignment, AtomicInteger reassignments) {
        for (int attempt = 0; attempt < workers.size() * 3; attempt++) {
            WorkerClient worker = workers.get(assignment[p]);
            try {
                callWithTimeout(() -> {
                    worker.load(job + "-" + p, data);
                    return null;
                });
                return;
            } catch (RuntimeException e) {
                synchronized (assignment) {
                    assignment[p] = (assignment[p] + 1) % workers.size();
                }
                reassignments.incrementAndGet();
                log.warn("Partition {} impossible à charger sur {}, essai sur un autre Worker", p, worker.name());
            }
        }
        throw new IllegalStateException("Partition " + p + " impossible à charger");
    }

    // Si le Worker d'une partition tombe, on recharge la partition ailleurs et on rejoue l'étape.
    private int[] stepWithFailover(String job, int p, int[] frontier, PartitionData data,
                                   int[] assignment, AtomicInteger reassignments) {
        for (int attempt = 0; attempt < workers.size() * 3; attempt++) {
            WorkerClient worker;
            synchronized (assignment) {
                worker = workers.get(assignment[p]);
            }
            try {
                return callWithTimeout(() -> worker.bfsStep(new BfsStep(job + "-" + p, frontier)));
            } catch (RuntimeException e) {
                log.warn("Étape de la partition {} en échec sur {}, partition déplacée", p, worker.name());
                synchronized (assignment) {
                    assignment[p] = (assignment[p] + 1) % workers.size();
                }
                reassignments.incrementAndGet();
                loadWithFailover(job, p, data, assignment, reassignments);
            }
        }
        throw new IllegalStateException("Étape impossible pour la partition " + p);
    }

    private <T> T callWithTimeout(Supplier<T> call) {
        CompletableFuture<T> future = CompletableFuture.supplyAsync(call, calls);
        try {
            return future.get(taskTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        calls.shutdownNow();
    }
}
