package com.finora.dao;

import com.finora.model.Category;
import com.finora.model.CategoryType;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public class CategoryDao extends BaseDao implements Dao<Category> {

    @Override
    protected String tableName() {
        return "categories";
    }

    public List<Category> findAll() {
        String sql = "SELECT id, name, type FROM categories ORDER BY type, name";
        return query(sql, this::toCategory);
    }

    public List<Category> findAllWithStats(LocalDate from, LocalDate to) {
        String sql = "SELECT c.id, c.name, c.type, COUNT(t.id) AS transaction_count, "
                + "COALESCE(SUM(CASE WHEN t.transaction_date BETWEEN ? AND ? THEN t.amount ELSE 0 END), 0) "
                + "AS month_total "
                + "FROM categories c LEFT JOIN transactions t ON t.category_id = c.id "
                + "GROUP BY c.id, c.name, c.type ORDER BY c.type, c.name";

        return query(sql, resultSet -> {
            Category category = toCategory(resultSet);
            category.setTransactionCount(resultSet.getInt("transaction_count"));
            category.setMonthTotal(resultSet.getBigDecimal("month_total"));
            return category;
        }, from, to);
    }

    @Override
    public int insert(Category category) {
        String sql = "INSERT INTO categories (name, type) VALUES (?, ?)";
        return executeUpdate(sql, category.getName(), category.getType().name());
    }

    @Override
    public int update(Category category) {
        String sql = "UPDATE categories SET name = ?, type = ? WHERE id = ?";
        return executeUpdate(sql, category.getName(), category.getType().name(), category.getId());
    }

    public boolean isReferenced(int categoryId) {
        String sql = "SELECT EXISTS(SELECT 1 FROM transactions WHERE category_id = ?) "
                + "OR EXISTS(SELECT 1 FROM budgets WHERE category_id = ?) AS referenced";

        Boolean referenced = queryOne(sql, resultSet -> resultSet.getInt("referenced") > 0,
                categoryId, categoryId);
        return Boolean.TRUE.equals(referenced);
    }

    @Override
    public int delete(int categoryId) {
        return deleteById(categoryId);
    }

    private Category toCategory(ResultSet resultSet) throws SQLException {
        return new Category(
                resultSet.getInt("id"),
                resultSet.getString("name"),
                CategoryType.valueOf(resultSet.getString("type"))
        );
    }
}
