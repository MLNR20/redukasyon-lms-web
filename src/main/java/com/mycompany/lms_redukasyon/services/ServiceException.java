package com.mycompany.lms_redukasyon.services;

/**
 * A request a service refuses. The message is meant for the user; the status is the HTTP status that
 * describes the refusal.
 */
public class ServiceException extends RuntimeException {

    private final int status;

    private ServiceException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    public static ServiceException badRequest(String message) {
        return new ServiceException(400, message);
    }

    public static ServiceException unauthorized(String message) {
        return new ServiceException(401, message);
    }

    public static ServiceException forbidden(String message) {
        return new ServiceException(403, message);
    }

    public static ServiceException notFound(String message) {
        return new ServiceException(404, message);
    }

    public static ServiceException conflict(String message) {
        return new ServiceException(409, message);
    }
}
