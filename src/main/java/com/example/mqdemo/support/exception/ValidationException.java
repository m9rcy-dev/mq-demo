package com.example.mqdemo.support.exception;

public class ValidationException extends NonRetryableProcessingException {
    public ValidationException(String message) {
        super(message);
    }
}
