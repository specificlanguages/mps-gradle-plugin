package com.specificlanguages.mps.internal.worker.protocol;

import java.util.List;

/**
 * The result of one make.
 *
 * @param errors the error messages of MPS; the make succeeded if there are none
 */
public record MakeResult(List<String> errors) {
    public MakeResult {
        errors = List.copyOf(errors);
    }

    public boolean successful() {
        return errors.isEmpty();
    }
}
