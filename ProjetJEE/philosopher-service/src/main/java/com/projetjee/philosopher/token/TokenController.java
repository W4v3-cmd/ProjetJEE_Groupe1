package com.projetjee.philosopher.token;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// Reçoit les messages des autres philosophes (partie 3.3). Actif seulement en mode token.
@RestController
@RequestMapping("/token")
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
public class TokenController {

    private final TokenNode node;

    public TokenController(TokenNode node) {
        this.node = node;
    }

    @PostMapping("/request")
    public void request(@RequestBody TokenRequest request) {
        node.onRequest(request);
    }

    @PostMapping("/release")
    public void release(@RequestBody TokenRelease release) {
        node.onRelease(release);
    }

    @PostMapping("/transfer")
    public void transfer(@RequestBody TokenTransfer transfer) {
        node.onToken(transfer);
    }

    // Pour déboguer et analyser les traces : jetons détenus, file des demandes, horloge.
    @GetMapping("/state")
    public Map<String, Object> state() {
        List<TokenRequest> pending = node.pendingRequests();
        return Map.of(
                "clock", node.clock(),
                "heldForks", node.heldForks(),
                "eating", node.isEating(),
                "pendingRequests", pending);
    }
}
