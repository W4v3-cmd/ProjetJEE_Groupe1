package com.projetjee.supervisor;

import com.projetjee.common.ForkStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

// Contrat des routes : voir docs/api.md
@RestController
@RequestMapping("/forks")
public class ForkController {

    private static final Logger log = LoggerFactory.getLogger(ForkController.class);

    private final ForkTable table;

    public ForkController(ForkTable table) {
        this.table = table;
    }

    @GetMapping
    public List<ForkStatus> all() {
        List<ForkStatus> result = new ArrayList<>();
        for (int f = 0; f < table.count(); f++) {
            result.add(status(f));
        }
        return result;
    }

    @GetMapping("/{id}")
    public ForkStatus one(@PathVariable int id) {
        return status(id);
    }

    @PostMapping("/{id}/acquire")
    public ResponseEntity<Void> acquire(@PathVariable int id, @RequestParam int philosopherId) {
        boolean granted = table.acquire(id, philosopherId);
        log.info("P{} demande F{} : {}", philosopherId, id, granted ? "accordée" : "refusée");
        return granted ? ResponseEntity.ok().build() : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @PostMapping("/{id}/release")
    public ResponseEntity<Void> release(@PathVariable int id, @RequestParam int philosopherId) {
        boolean released = table.release(id, philosopherId);
        log.info("P{} rend F{} : {}", philosopherId, id, released ? "acceptée" : "refusée");
        return released ? ResponseEntity.ok().build() : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @PostMapping("/pair/acquire")
    public ResponseEntity<Void> acquirePair(@RequestParam int left, @RequestParam int right, @RequestParam int philosopherId) {
        boolean granted = table.acquireBoth(left, right, philosopherId);
        log.info("P{} demande F{} et F{} : {}", philosopherId, left, right, granted ? "accordées" : "refusées");
        return granted ? ResponseEntity.ok().build() : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @PostMapping("/pair/release")
    public ResponseEntity<Void> releasePair(@RequestParam int left, @RequestParam int right, @RequestParam int philosopherId) {
        boolean released = table.releaseBoth(left, right, philosopherId);
        return released ? ResponseEntity.ok().build() : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    private ForkStatus status(int forkId) {
        Integer holder = table.holder(forkId);
        return new ForkStatus(forkId, holder == null, holder);
    }
}
