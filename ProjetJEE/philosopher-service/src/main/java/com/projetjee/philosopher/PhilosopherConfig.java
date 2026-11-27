package com.projetjee.philosopher;

import com.projetjee.philosopher.graph.DegreeWorker;
import com.projetjee.philosopher.graph.GraphMaster;
import com.projetjee.philosopher.graph.HttpWorkerClient;
import com.projetjee.philosopher.graph.WorkerClient;
import com.projetjee.philosopher.token.HttpTransport;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.ExponentialBackoffRetry;
import com.projetjee.philosopher.token.TokenForks;
import com.projetjee.philosopher.token.TokenNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

// Choisit la façon d'obtenir les fourchettes selon philosopher.mode (une par partie de l'énoncé).
@Configuration
public class PhilosopherConfig {

    @Value("${philosopher.id}")
    private int id;

    @Value("${philosopher.count}")
    private int count;

    @Value("${philosopher.retry-delay-ms}")
    private long retryDelayMs;

    @Bean
    public Philosopher philosopher(MonitorClient monitor, Forks forks,
                                   @Value("${philosopher.min-duration-ms}") long minDurationMs,
                                   @Value("${philosopher.max-duration-ms}") long maxDurationMs) {
        return new Philosopher(id, monitor, forks, minDurationMs, maxDurationMs);
    }

    // Partie 1
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "free", matchIfMissing = true)
    public Forks noForks() {
        return new NoForks();
    }

    // Partie 2
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "supervised")
    public Forks supervisedForks(SupervisorClient supervisor) {
        return new SupervisedForks(id, leftFork(), rightFork(), supervisor, retryDelayMs);
    }

    // Parties 3.1 et 3.2
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "pair")
    public Forks pairForks(SupervisorClient supervisor) {
        return new PairForks(id, leftFork(), rightFork(), supervisor, retryDelayMs);
    }

    // Partie 3.3
    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
    public TokenNode tokenNode(@Value("${philosopher.peers:}") List<String> peers,
                               @Value("${philosopher.base-port}") int basePort,
                               @Value("${philosopher.token.resend-delay-ms}") long resendDelayMs) {
        List<String> urls = peerUrls(peers, basePort);
        List<Integer> others = new ArrayList<>();
        for (int p = 0; p < count; p++) {
            if (p != id) {
                others.add(p);
            }
        }
        return new TokenNode(id, leftFork(), others, new HttpTransport(urls),
                Executors.newScheduledThreadPool(2), resendDelayMs);
    }

    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
    public Forks tokenForks(TokenNode node) {
        return new TokenForks(node, leftFork(), rightFork());
    }

    // Partie 3.4
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "zookeeper")
    public CuratorFramework curator(@Value("${zookeeper.connect}") String connect) {
        CuratorFramework client = CuratorFrameworkFactory.newClient(connect, new ExponentialBackoffRetry(200, 5));
        client.start();
        return client;
    }

    @Bean
    @ConditionalOnProperty(name = "philosopher.mode", havingValue = "zookeeper")
    public Forks zooKeeperForks(CuratorFramework curator) {
        return new ZooKeeperForks(curator, leftFork(), rightFork());
    }

    // Partie 5 : chaque philosophe peut être Worker...
    @Bean
    public DegreeWorker degreeWorker() {
        return new DegreeWorker();
    }

    // ...et Master : ses Workers sont les autres philosophes.
    @Bean(destroyMethod = "close")
    public GraphMaster graphMaster(@Value("${philosopher.peers:}") List<String> peers,
                                  @Value("${philosopher.base-port}") int basePort,
                                  @Value("${graph.task-timeout-ms}") long taskTimeoutMs) {
        List<String> urls = peerUrls(peers, basePort);
        List<WorkerClient> workers = new ArrayList<>();
        for (int p = 0; p < urls.size(); p++) {
            if (p != id) {
                workers.add(new HttpWorkerClient(urls.get(p), Duration.ofMillis(taskTimeoutMs * 2)));
            }
        }
        if (workers.isEmpty()) {
            workers.add(new HttpWorkerClient(urls.get(id), Duration.ofMillis(taskTimeoutMs * 2)));   // seul à table : il travaille pour lui-même
        }
        return new GraphMaster(workers, taskTimeoutMs);
    }

    // Adresses des philosophes : philosopher.peers si elle est donnée, sinon localhost:8081, 8082...
    List<String> peerUrls(List<String> peers, int basePort) {
        if (peers.size() == count) {
            return peers;
        }
        List<String> urls = new ArrayList<>();
        for (int p = 0; p < count; p++) {
            urls.add("http://localhost:" + (basePort + p));
        }
        return urls;
    }

    // Fourchette gauche du philosophe i = i, fourchette droite = (i + 1) % N
    int leftFork() {
        return id;
    }

    int rightFork() {
        return (id + 1) % count;
    }
}
