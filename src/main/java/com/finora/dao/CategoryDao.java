package com.finora.dao;

import com.finora.config.DatabaseConnection;
import com.finora.model.Category;
import com.finora.model.CategoryType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class CategoryDao {

    public List<Category> findAll() throws SQLException {
        String sql = "SELECT id, name, type FROM categories ORDER BY type, name";
        List<Category> categories = new ArrayList<>();

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {

            while (resultSet.next()) {
                categories.add(new Category(
                        resultSet.getInt("id"),
                        resultSet.getString("name"),
                        CategoryType.valueOf(resultSet.getString("type"))
                ));
            }
        }
        return categories;
    }

    public List<Category> findAllWithStats(LocalDate from, LocalDate to) throws SQLException {
        String sql = "SELECT c.id, c.name, c.type, COUNT(t.id) AS transaction_count, "
                + "COALESCE(SUM(CASE WHEN t.transaction_date BETWEEN ? AND ? THEN t.amount ELSE 0 END), 0) "
                + "AS month_total "
                + "FROM categories c LEFT JOIN transactions t ON t.category_id = c.id "
                + "GROUP BY c.id, c.name, c.type ORDER BY c.type, c.name";
        List<Category> categories = new ArrayList<>();

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setDate(1, java.sql.Date.valueOf(from));
            statement.setDate(2, java.sql.Date.valueOf(to));

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    Category category = new Category(
                            resultSet.getInt("id"),
                            resultSet.getString("name"),
                            CategoryType.valueOf(resultSet.getString("type"))
                    );
                    category.setTransactionCount(resultSet.getInt("transaction_count"));
                    category.setMonthTotal(resultSet.getBigDecimal("month_total"));
                    categories.add(category);
                }
            }
        }
        return categories;
    }

    public int insert(Category category) throws SQLException {
        String sql = "INSERT INTO categories (name, type) VALUES (?, ?)";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, category.getName());
            statement.setString(2, category.getType().name());
            return statement.executeUpdate();
        }
    }

    public int update(Category category) throws SQLException {
        String sql = "UPDATE categories SET name = ?, type = ? WHERE id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, category.getName());
            statement.setString(2, category.getType().name());
            statement.setInt(3, category.getId());
            return statement.executeUpdate();
        }
    }

    public boolean isReferenced(int categoryId) throws SQLException {
        String sql = "SELECT EXISTS(SELECT 1 FROM transactions WHERE category_id = ?) "
                + "OR EXISTS(SELECT 1 FROM budgets WHERE category_id = ?) AS referenced";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, categoryId);
            statement.setInt(2, categoryId);

            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getInt("referenced") > 0;
            }
        }
    }

    public int delete(int categoryId) throws SQLException {
        String sql = "DELETE FROM categories WHERE id = ?";

        try (Connection connection = DatabaseConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, categoryId);
            return statement.executeUpdate();
        }
    }
}
