package com.projetjee.supervisor;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class UnknownForkException extends RuntimeException {

    public UnknownForkException(int forkId) {
        super("Fourchette inconnue : " + forkId);
    }
}
