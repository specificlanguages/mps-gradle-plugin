package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * What MPS in a worker process is started with.
 *
 * @param mpsHome the MPS home folder
 * @param pluginRoots directories searched recursively for IDEA plugins
 * @param pathVariables path variables, by name
 */
public record WorkerIdentity(String mpsHome, List<String> pluginRoots, Map<String, String> pathVariables)
        implements Serializable {
    public WorkerIdentity {
        pluginRoots = List.copyOf(pluginRoots);
        pathVariables = Map.copyOf(pathVariables);
    }
}
