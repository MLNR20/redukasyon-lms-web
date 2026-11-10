package com.mycompany.lms_redukasyon.util;

/**
 * Thrown by {@link CancellationToken#throwIfCancellationRequested()} when the work was cancelled.
 * Unchecked, so it can pass through lambdas and stream code; catch it where you want to stop quietly.
 */
public class OperationCancelledException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public OperationCancelledException() {
        super("The operation was cancelled.");
    }
}
