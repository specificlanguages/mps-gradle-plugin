package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;

/**
 * One module make.
 *
 * @param targets   descriptor files of the modules to make
 * @param closure   descriptor files of the other modules the make needs loaded
 * @param javaLevel Java language level to compile for, or null for the default of MPS
 */
public record MakeRequest(List<String> targets, List<String> closure, GeneratorOptions generatorOptions,
                          String javaLevel) implements Serializable {
    public MakeRequest {
        targets = List.copyOf(targets);
        closure = List.copyOf(closure);
    }
}
