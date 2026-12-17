package com.finora.dao;

/**
 * Kontrak operasi tulis yang sama bentuknya untuk semua entitas.
 * Pembacaan data tidak disertakan karena filternya berbeda per entitas.
 */
public interface Dao<T> {

    int insert(T item);

    int update(T item);

    int delete(int id);
}
