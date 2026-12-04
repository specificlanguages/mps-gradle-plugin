package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * What MPS in a worker process is started with.
 *
 * @param mpsHome      the MPS home folder
 * @param libraryRoots folders and jars of packaged artifacts, searched for plugins and libraries
 * @param macros       path macros
 */
public record WorkerIdentity(String mpsHome, List<String> libraryRoots, Map<String, String> macros)
        implements Serializable {
    public WorkerIdentity {
        libraryRoots = List.copyOf(libraryRoots);
        macros = Map.copyOf(macros);
    }
}
