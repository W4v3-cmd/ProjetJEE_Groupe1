package com.projetjee.philosopher.graph;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// Routes d'un philosophe quand il joue le rôle de Worker (partie 5). Contrat : docs/api.md
@RestController
public class GraphWorkerController {

    private final DegreeWorker worker;
    private final long delayMs;

    public GraphWorkerController(DegreeWorker worker, @Value("${graph.worker.delay-ms}") long delayMs) {
        this.worker = worker;
        this.delayMs = delayMs;
    }

    @PostMapping("/graph/degree")
    public DegreeResult degree(@RequestBody DegreeTask task) throws InterruptedException {
        simulateSlowWorker();
        return worker.degrees(task);
    }

    @PutMapping("/graph/partitions/{key}")
    public void load(@PathVariable String key, @RequestBody PartitionData data) {
        worker.load(key, data);
    }

    @PostMapping("/graph/bfs-step")
    public ResponseEntity<int[]> bfsStep(@RequestBody BfsStep step) throws InterruptedException {
        simulateSlowWorker();
        int[] successors = worker.bfsStep(step);
        return successors == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(successors);
    }

    // graph.worker.delay-ms > 0 rend ce Worker lent exprès (tests de résilience).
    private void simulateSlowWorker() throws InterruptedException {
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
    }
}
