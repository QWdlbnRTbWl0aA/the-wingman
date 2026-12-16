package com.wingman.sammy.exceptions;

public class WriteFileException extends IllegalStateException {
    public WriteFileException(String message) {
        super(message);
    }
    public WriteFileException(String message, Throwable e){
        super(message, e);
    }
}
