package com.finora.dao;

import com.finora.model.Budget;
import com.finora.model.BudgetSummary;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

public class BudgetDao extends BaseDao implements Dao<Budget> {

    @Override
    protected String tableName() {
        return "budgets";
    }

    public List<BudgetSummary> findAll(int month, int year) {
        YearMonth period = YearMonth.of(year, month);
        LocalDate firstDay = period.atDay(1);
        LocalDate lastDay = period.atEndOfMonth();

        String sql = "SELECT b.id, b.category_id, b.amount, b.month, b.year, "
                + "c.name AS category_name, COALESCE(SUM(t.amount), 0) AS spent "
                + "FROM budgets b "
                + "JOIN categories c ON c.id = b.category_id "
                + "LEFT JOIN transactions t ON t.category_id = b.category_id "
                + "AND t.transaction_date BETWEEN ? AND ? "
                + "WHERE b.month = ? AND b.year = ? "
                + "GROUP BY b.id, b.category_id, b.amount, b.month, b.year, c.name "
                + "ORDER BY c.name";

        return query(sql, resultSet -> {
            Budget budget = new Budget(
                    resultSet.getInt("id"),
                    resultSet.getInt("category_id"),
                    resultSet.getBigDecimal("amount"),
                    resultSet.getInt("month"),
                    resultSet.getInt("year")
            );
            return new BudgetSummary(
                    budget,
                    resultSet.getString("category_name"),
                    resultSet.getBigDecimal("spent")
            );
        }, firstDay, lastDay, month, year);
    }

    public boolean existsDuplicate(int categoryId, int month, int year, int excludeId) {
        String sql = "SELECT COUNT(*) FROM budgets "
                + "WHERE category_id = ? AND month = ? AND year = ? AND id <> ?";

        Integer count = queryOne(sql, resultSet -> resultSet.getInt(1),
                categoryId, month, year, excludeId);
        return count != null && count > 0;
    }

    @Override
    public int insert(Budget budget) {
        String sql = "INSERT INTO budgets (category_id, amount, month, year) VALUES (?, ?, ?, ?)";
        return executeUpdate(sql,
                budget.getCategoryId(), budget.getAmount(), budget.getMonth(), budget.getYear());
    }

    @Override
    public int update(Budget budget) {
        String sql = "UPDATE budgets SET category_id = ?, amount = ?, month = ?, year = ? WHERE id = ?";
        return executeUpdate(sql,
                budget.getCategoryId(), budget.getAmount(), budget.getMonth(), budget.getYear(),
                budget.getId());
    }

    @Override
    public int delete(int budgetId) {
        return deleteById(budgetId);
    }
}
