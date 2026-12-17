package com.finora.dao;

import com.finora.config.DatabaseConnection;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Kerangka akses JDBC bersama: koneksi, binding parameter, dan pembungkusan error.
 * Subclass hanya menyediakan SQL dan pemetaan baris.
 */
public abstract class BaseDao {

    protected abstract String tableName();

    protected <T> List<T> query(String sql, RowMapper<T> mapper, Object... parameters) {
        List<T> results = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    results.add(mapper.map(resultSet));
                }
            }
        } catch (SQLException exception) {
            throw new DataAccessException(
                    "Gagal membaca data " + tableName() + ": " + exception.getMessage(), exception);
        }
        return results;
    }

    protected <T> T queryOne(String sql, RowMapper<T> mapper, Object... parameters) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? mapper.map(resultSet) : null;
            }
        } catch (SQLException exception) {
            throw new DataAccessException(
                    "Gagal membaca data " + tableName() + ": " + exception.getMessage(), exception);
        }
    }

    protected int executeUpdate(String sql, Object... parameters) {
        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        } catch (SQLException exception) {
            throw new DataAccessException(
                    "Gagal menyimpan data " + tableName() + ": " + exception.getMessage(), exception);
        }
    }

    protected int deleteById(int id) {
        return executeUpdate("DELETE FROM " + tableName() + " WHERE id = ?", id);
    }
    // shortcut: nama tabel disisipkan ke SQL, jadi tableName() wajib konstanta internal, bukan input pengguna.

    private void bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int index = 0; index < parameters.length; index++) {
            bindValue(statement, index + 1, parameters[index]);
        }
    }

    private void bindValue(PreparedStatement statement, int index, Object value) throws SQLException {
        if (value == null) {
            statement.setObject(index, null);
        } else if (value instanceof String text) {
            statement.setString(index, text);
        } else if (value instanceof Integer number) {
            statement.setInt(index, number);
        } else if (value instanceof BigDecimal amount) {
            statement.setBigDecimal(index, amount);
        } else if (value instanceof LocalDate date) {
            statement.setDate(index, java.sql.Date.valueOf(date));
        } else if (value instanceof LocalDateTime dateTime) {
            statement.setTimestamp(index, java.sql.Timestamp.valueOf(dateTime));
        } else {
            throw new IllegalArgumentException(
                    "Tipe parameter tidak didukung: " + value.getClass().getName());
        }
    }
}
