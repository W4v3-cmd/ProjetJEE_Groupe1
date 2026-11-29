package com.projetjee.philosopher.graph;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

// Le philosophe à qui on envoie ces requêtes joue le rôle de Master : il génère le graphe (reproductible grâce
// à la graine), lance le calcul distribué sur les autres philosophes, et le compare au calcul séquentiel.
@RestController
public class GraphMasterController {

    private final GraphMaster master;

    public GraphMasterController(GraphMaster master) {
        this.master = master;
    }

    @PostMapping("/graph/master/degrees")
    public Map<String, Object> degrees(@RequestParam int nodes, @RequestParam int edges,
                                       @RequestParam(defaultValue = "1") long seed,
                                       @RequestParam(defaultValue = "0") int partitions,
                                       @RequestParam(defaultValue = "0") int workPerEdge) {
        Graph graph = Graph.random(nodes, edges, seed);
        int parts = partitions > 0 ? partitions : master.workerCount();

        long start = System.nanoTime();
        int[] expected = graph.sequentialDegrees();
        long sequentialMs = (System.nanoTime() - start) / 1_000_000;
        GraphMaster.DegreeReport report = master.degrees(graph, parts, workPerEdge);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodes", nodes);
        result.put("edges", edges);
        result.put("workers", master.workerCount());
        result.put("partitions", report.tasks());
        result.put("correct", Arrays.equals(expected, report.degrees()));
        result.put("distributedMs", report.millis());
        result.put("sequentialMs", sequentialMs);
        result.put("reassignments", report.reassignments());
        result.put("duplicatesIgnored", report.duplicatesIgnored());
        result.put("maxDegree", Arrays.stream(report.degrees()).max().orElse(0));
        return result;
    }

    @PostMapping("/graph/master/reachability")
    public Map<String, Object> reachability(@RequestParam int nodes, @RequestParam int edges,
                                            @RequestParam(defaultValue = "1") long seed,
                                            @RequestParam int source, @RequestParam int target) {
        Graph graph = Graph.random(nodes, edges, seed);
        boolean expected = graph.sequentialReachable(source, target);
        GraphMaster.ReachReport report = master.reachable(graph, source, target);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("source", source);
        result.put("target", target);
        result.put("reachable", report.reachable());
        result.put("correct", expected == report.reachable());
        result.put("levels", report.levels());
        result.put("distributedMs", report.millis());
        result.put("reassignments", report.reassignments());
        return result;
    }
}
