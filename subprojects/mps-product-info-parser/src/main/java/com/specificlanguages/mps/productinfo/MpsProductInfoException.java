package com.specificlanguages.mps.productinfo;

/** Thrown when the launch information of an MPS installation cannot be determined from its product descriptor. */
public class MpsProductInfoException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public MpsProductInfoException(String message) {
        super(message);
    }

    public MpsProductInfoException(String message, Throwable cause) {
        super(message, cause);
    }
}
