package com.finora.dao;

/**
 * Kegagalan akses basis data yang sudah dibungkus konteks tabel dan operasi.
 */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
