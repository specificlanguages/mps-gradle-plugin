package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * What MPS in a worker process (make worker or module-deps worker) is started with. MPS takes these only when it
 * starts, so a worker process handles requests for one identity only.
 *
 * @param mpsHome the MPS home directory
 * @param artifactRoots directories searched recursively for packaged modules and IDEA plugins to load
 * @param pathVariables path variables, by name
 */
public record WorkerIdentity(String mpsHome, List<String> artifactRoots, Map<String, String> pathVariables)
        implements Serializable {
    public WorkerIdentity {
        artifactRoots = List.copyOf(artifactRoots);
        pathVariables = Map.copyOf(pathVariables);
    }
}
