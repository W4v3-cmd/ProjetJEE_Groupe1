package com.projetjee.philosopher.graph;

// Comment le Master parle à un Worker. En HTTP : HttpWorkerClient. Les tests utilisent de faux Workers (lents, en panne).
public interface WorkerClient {

    String name();

    DegreeResult degrees(DegreeTask task);

    void load(String partitionKey, PartitionData data);

    // Lance une exception si la partition n'est pas chargée sur ce Worker.
    int[] bfsStep(BfsStep step);
}
