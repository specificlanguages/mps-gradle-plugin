package com.specificlanguages.mps.internal.worker.protocol;

import java.util.List;

/**
 * The result of a make request.
 *
 * @param errors the error messages of MPS; MPS made the modules if there are none
 */
public record MakeResult(List<String> errors) {
    public MakeResult {
        errors = List.copyOf(errors);
    }

    public boolean successful() {
        return errors.isEmpty();
    }
}
