package com.specificlanguages.mps.deps;

/**
 * Thrown when a {@code .deps.json} file cannot be parsed, has an unsupported schema version, or is invalid, or when a
 * build model or build project macro cannot be extracted or resolved.
 */
public class ModuleDepsFormatException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ModuleDepsFormatException(String message) {
        super(message);
    }

    public ModuleDepsFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
