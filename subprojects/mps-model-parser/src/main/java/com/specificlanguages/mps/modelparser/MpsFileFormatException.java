package com.specificlanguages.mps.modelparser;

/** Thrown when an MPS file does not have the expected structure or uses an unsupported format. */
public class MpsFileFormatException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public MpsFileFormatException(String message) {
        super(message);
    }

    public MpsFileFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
