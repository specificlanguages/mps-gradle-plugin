package com.specificlanguages.mps.internal.worker.protocol;

/** MPS in a worker process, which extracts or checks {@code <descriptor>.deps.json} files. */
public interface ModuleDepsWorker {
    /** Runs extraction or verification for {@code request} in an MPS environment started with {@code identity}. */
    ExtractModuleDepsResult extract(WorkerIdentity identity, ExtractModuleDepsRequest request) throws Exception;

    /** The log file that MPS in this worker writes. */
    String logFile();
}
