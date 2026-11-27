package com.projetjee.zookeeper;

import org.apache.curator.test.TestingServer;

// Démarre un serveur ZooKeeper local (port 2181 par défaut) pour ./run.sh 5 zookeeper.
// Pour un vrai déploiement, on utiliserait plutôt l'image Docker officielle "zookeeper".
public class ZooKeeperDevServer {

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 2181;
        try (TestingServer server = new TestingServer(port, true)) {
            System.out.println("ZooKeeper prêt : " + server.getConnectString());
            Thread.currentThread().join();   // tourne jusqu'à Ctrl+C
        }
    }
}
