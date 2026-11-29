package com.projetjee.integration;

import com.projetjee.monitor.EventStore;
import com.projetjee.monitor.MonitorApplication;
import com.projetjee.philosopher.PhilosopherApplication;
import com.projetjee.supervisor.SupervisorApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntFunction;

// Démarre de vrais microservices (moniteur, superviseur, philosophes) dans le même processus,
// chacun avec son propre serveur web et son propre port. Ils communiquent en HTTP comme en production.
class Cluster implements AutoCloseable {

    final int monitorPort = freePort();
    final int supervisorPort = freePort();
    private final List<ConfigurableApplicationContext> contexts = new ArrayList<>();
    private final List<ConfigurableApplicationContext> philosophers = new ArrayList<>();
    private ConfigurableApplicationContext monitor;

    Cluster startMonitor(String... extra) {
        List<String> properties = new ArrayList<>(List.of("server.port=" + monitorPort));
        properties.addAll(List.of(extra));
        monitor = start(MonitorApplication.class, properties.toArray(String[]::new));
        return this;
    }

    Cluster startSupervisor(int forks, boolean locking) {
        start(SupervisorApplication.class,
                "server.port=" + supervisorPort,
                "forks.count=" + forks,
                "supervisor.locking=" + locking);
        return this;
    }

    // Lance n philosophes dans le mode donné. Les durées sont courtes pour avoir beaucoup de repas en peu de temps.
    List<Integer> startPhilosophers(int n, String mode, long minDurationMs, long maxDurationMs) {
        return startPhilosophers(n, mode, minDurationMs, maxDurationMs, i -> List.of());
    }

    // extra(i) = propriétés supplémentaires pour le philosophe i (par exemple un Worker lent).
    List<Integer> startPhilosophers(int n, String mode, long minDurationMs, long maxDurationMs,
                                    IntFunction<List<String>> extra) {
        List<Integer> ports = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ports.add(freePort());
        }
        List<String> urls = ports.stream().map(p -> "http://localhost:" + p).toList();
        for (int i = 0; i < n; i++) {
            List<String> properties = new ArrayList<>(List.of(
                    "server.port=" + ports.get(i),
                    "philosopher.id=" + i,
                    "philosopher.count=" + n,
                    "philosopher.mode=" + mode,
                    "philosopher.peers=" + String.join(",", urls),
                    "philosopher.min-duration-ms=" + minDurationMs,
                    "philosopher.max-duration-ms=" + maxDurationMs,
                    "philosopher.retry-delay-ms=10",
                    "philosopher.token.resend-delay-ms=50",
                    "philosopher.base-port=8081",
                    "monitor.url=http://localhost:" + monitorPort,
                    "supervisor.url=http://localhost:" + supervisorPort,
                    "graph.task-timeout-ms=5000",
                    "graph.worker.delay-ms=0"));
            for (String override : extra.apply(i)) {   // remplace la valeur par défaut de la même propriété
                String key = override.substring(0, override.indexOf('=') + 1);
                properties.removeIf(p -> p.startsWith(key));
                properties.add(override);
            }
            philosophers.add(start(PhilosopherApplication.class, properties.toArray(String[]::new)));
        }
        return ports;
    }

    // Arrête un philosophe (simule une panne).
    void stopPhilosopher(int i) {
        philosophers.get(i).close();
    }

    // Les événements reçus par le vrai moniteur.
    EventStore events() {
        return monitor.getBean(EventStore.class);
    }

    // Les propriétés sont passées comme des arguments de ligne de commande (--clé=valeur), prioritaires :
    // dans un seul processus, les trois services partagent le même classpath et un seul application.properties est lu.
    private ConfigurableApplicationContext start(Class<?> application, String... properties) {
        List<String> args = new ArrayList<>();
        for (String property : properties) {
            args.add("--" + property);
        }
        args.add("--spring.main.banner-mode=off");
        args.add("--spring.jmx.enabled=false");
        ConfigurableApplicationContext context = new SpringApplicationBuilder(application)
                .run(args.toArray(String[]::new));
        contexts.add(context);
        return context;
    }

    // On arrête dans l'ordre inverse : philosophes d'abord, moniteur en dernier.
    @Override
    public void close() {
        List<ConfigurableApplicationContext> reversed = new ArrayList<>(contexts);
        Collections.reverse(reversed);
        reversed.forEach(ConfigurableApplicationContext::close);
    }

    static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
