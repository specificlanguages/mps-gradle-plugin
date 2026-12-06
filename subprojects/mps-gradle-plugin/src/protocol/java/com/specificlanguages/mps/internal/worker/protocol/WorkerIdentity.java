package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * What MPS in a make worker is started with. MPS takes these only when it starts, so a worker process makes modules for
 * one identity only.
 *
 * @param mpsHome the MPS home directory
 * @param artifactRoots directories that are searched recursively for IDEA plugins to load
 * @param pathVariables path variables, by name
 */
public record WorkerIdentity(String mpsHome, List<String> artifactRoots, Map<String, String> pathVariables)
        implements Serializable {
    public WorkerIdentity {
        artifactRoots = List.copyOf(artifactRoots);
        pathVariables = Map.copyOf(pathVariables);
    }
}
