package com.specificlanguages.mps.internal.worker.protocol;

/** MPS in a worker process, which makes modules. Implemented by the worker code. */
public interface MakeWorker {
    /**
     * Makes modules. The first make request starts MPS with {@code identity}; later make requests must pass the same
     * identity.
     */
    MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception;

    /** The log file that MPS in this worker writes, also when MPS failed to start. */
    String logFile();
}
