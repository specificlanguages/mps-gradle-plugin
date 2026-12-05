package com.specificlanguages.mps.internal.worker.protocol;

/** MPS in a worker process, which makes modules. Implemented by the worker code. */
public interface MakeWorker {
    /**
     * Starts MPS unless it is already running. MPS takes the identity only when it starts, so the plugin runs makes for
     * different identities in different worker processes; a different identity here fails.
     */
    void start(WorkerIdentity identity) throws InterruptedException;

    /** Runs one module make. */
    MakeResult make(MakeRequest request) throws Exception;
}
