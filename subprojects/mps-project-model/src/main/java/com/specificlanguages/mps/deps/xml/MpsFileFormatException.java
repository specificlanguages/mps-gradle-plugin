package com.specificlanguages.mps.deps.xml;

import java.io.Serial;

/** Thrown when an MPS descriptor or model XML file does not have the expected structure or uses an unsupported format. */
public class MpsFileFormatException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    public MpsFileFormatException(String message) {
        super(message);
    }

    public MpsFileFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
