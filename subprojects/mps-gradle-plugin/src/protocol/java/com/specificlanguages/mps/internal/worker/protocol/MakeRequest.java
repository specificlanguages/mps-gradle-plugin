package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;

/**
 * One make of modules.
 *
 * @param modules descriptor files of the modules to make
 * @param dependencies descriptor files of modules that the make loads as source modules, but doesn't make
 */
public record MakeRequest(List<String> modules, List<String> dependencies) implements Serializable {
    public MakeRequest {
        modules = List.copyOf(modules);
        dependencies = List.copyOf(dependencies);
    }
}
