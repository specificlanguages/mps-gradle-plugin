package com.specificlanguages.mps.internal.worker.protocol;

import java.io.Serializable;
import java.util.List;

/**
 * Result of extracting or verifying {@code <descriptor>.deps.json} files.
 *
 * @param writtenFiles paths of {@code .deps.json} files written or updated (when {@code checkOnly == false})
 * @param differences mismatch descriptions found on disk (when {@code checkOnly == true})
 * @param errors unexpected errors reported while running MPS
 */
public record ExtractModuleDepsResult(List<String> writtenFiles, List<String> differences, List<String> errors)
        implements Serializable {
    public ExtractModuleDepsResult {
        writtenFiles = List.copyOf(writtenFiles);
        differences = List.copyOf(differences);
        errors = List.copyOf(errors);
    }

    public boolean successful() {
        return errors.isEmpty() && differences.isEmpty();
    }
}
