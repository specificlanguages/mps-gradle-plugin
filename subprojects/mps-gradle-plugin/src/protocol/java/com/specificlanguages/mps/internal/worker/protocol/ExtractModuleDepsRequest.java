package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;

/**
 * Request to extract or verify checked-in {@code <descriptor>.deps.json} files for one or more MPS projects.
 *
 * @param mpsProjectDirectories directories containing {@code .mps} project metadata
 * @param checkOnly when {@code true}, compares extracted files against disk without modifying them
 */
public record ExtractModuleDepsRequest(List<String> mpsProjectDirectories, boolean checkOnly) implements Serializable {
    public ExtractModuleDepsRequest {
        mpsProjectDirectories = List.copyOf(mpsProjectDirectories);
    }
}
