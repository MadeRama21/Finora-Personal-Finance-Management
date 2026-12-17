package com.finora.dao;

import com.finora.model.CategorySummary;
import com.finora.model.CategoryType;
import com.finora.model.DashboardData;
import com.finora.model.MonthlyTotal;
import com.finora.model.Transaction;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TransactionDao extends BaseDao implements Dao<Transaction> {

    @Override
    protected String tableName() {
        return "transactions";
    }

    public List<Transaction> findAll(String search, CategoryType type, Integer categoryId,
                                     LocalDate from, LocalDate to) {
        StringBuilder sql = new StringBuilder(
                "SELECT t.id, t.category_id, t.amount, t.description, t.transaction_date, t.created_at, "
                        + "c.name AS category_name, c.type AS category_type "
                        + "FROM transactions t JOIN categories c ON c.id = t.category_id WHERE 1 = 1 ");

        List<Object> parameters = new ArrayList<>();

        if (type != null) {
            sql.append("AND c.type = ? ");
            parameters.add(type.name());
        }
        if (categoryId != null) {
            sql.append("AND t.category_id = ? ");
            parameters.add(categoryId);
        }
        if (from != null) {
            sql.append("AND t.transaction_date >= ? ");
            parameters.add(from);
        }
        if (to != null) {
            sql.append("AND t.transaction_date <= ? ");
            parameters.add(to);
        }
        if (search != null && !search.isBlank()) {
            sql.append("AND (LOWER(COALESCE(t.description, '')) LIKE ? OR LOWER(c.name) LIKE ?) ");
            String pattern = "%" + search.toLowerCase(Locale.ROOT) + "%";
            parameters.add(pattern);
            parameters.add(pattern);
        }
        sql.append("ORDER BY t.transaction_date DESC, t.id DESC");

        return query(sql.toString(), this::toTransaction, parameters.toArray());
    }

    public DashboardData getDashboardData(LocalDate from, LocalDate to, int recentLimit) {
        return new DashboardData(
                sumByType("INCOME", from, to),
                sumByType("EXPENSE", from, to),
                expenseByCategory(from, to),
                getMonthlyTotals(from, to),
                findRecent(recentLimit, from, to)
        );
    }

    public int countTransactions(LocalDate from, LocalDate to) {
        String sql = "SELECT COUNT(*) FROM transactions WHERE transaction_date BETWEEN ? AND ?";

        Integer count = queryOne(sql, resultSet -> resultSet.getInt(1), from, to);
        return count == null ? 0 : count;
    }

    @Override
    public int insert(Transaction transaction) {
        String sql = "INSERT INTO transactions (category_id, amount, description, transaction_date) "
                + "VALUES (?, ?, ?, ?)";

        return executeUpdate(sql,
                transaction.getCategoryId(),
                transaction.getAmount(),
                transaction.getDescription(),
                transaction.getTransactionDate());
    }

    @Override
    public int update(Transaction transaction) {
        String sql = "UPDATE transactions SET category_id = ?, amount = ?, description = ?, "
                + "transaction_date = ? WHERE id = ?";

        return executeUpdate(sql,
                transaction.getCategoryId(),
                transaction.getAmount(),
                transaction.getDescription(),
                transaction.getTransactionDate(),
                transaction.getId());
    }

    @Override
    public int delete(int transactionId) {
        return deleteById(transactionId);
    }

    /**
     * Balance across every transaction, independent of any period filter.
     */
    public BigDecimal getAllTimeBalance() {
        String sql = "SELECT COALESCE(SUM(CASE WHEN c.type = 'INCOME' THEN t.amount ELSE -t.amount END), 0) AS balance "
                + "FROM transactions t JOIN categories c ON c.id = t.category_id";

        BigDecimal balance = queryOne(sql, resultSet -> resultSet.getBigDecimal("balance"));
        return balance == null ? BigDecimal.ZERO : balance;
    }

    private BigDecimal sumByType(String type, LocalDate from, LocalDate to) {
        String sql = "SELECT COALESCE(SUM(t.amount), 0) AS total "
                + "FROM transactions t JOIN categories c ON c.id = t.category_id "
                + "WHERE c.type = ? AND t.transaction_date BETWEEN ? AND ?";

        BigDecimal total = queryOne(sql, resultSet -> resultSet.getBigDecimal("total"), type, from, to);
        return total == null ? BigDecimal.ZERO : total;
    }

    private List<CategorySummary> expenseByCategory(LocalDate from, LocalDate to) {
        String sql = "SELECT c.name AS category_name, SUM(t.amount) AS total "
                + "FROM transactions t JOIN categories c ON c.id = t.category_id "
                + "WHERE c.type = 'EXPENSE' AND t.transaction_date BETWEEN ? AND ? "
                + "GROUP BY c.id, c.name ORDER BY total DESC";

        return query(sql, resultSet -> new CategorySummary(
                resultSet.getString("category_name"),
                resultSet.getBigDecimal("total")
        ), from, to);
    }

    public List<MonthlyTotal> getMonthlyTotals(LocalDate from, LocalDate to) {
        String sql = "SELECT YEAR(t.transaction_date) AS tx_year, MONTH(t.transaction_date) AS tx_month, "
                + "SUM(CASE WHEN c.type = 'INCOME' THEN t.amount ELSE 0 END) AS income, "
                + "SUM(CASE WHEN c.type = 'EXPENSE' THEN t.amount ELSE 0 END) AS expense "
                + "FROM transactions t JOIN categories c ON c.id = t.category_id "
                + "WHERE t.transaction_date BETWEEN ? AND ? "
                + "GROUP BY YEAR(t.transaction_date), MONTH(t.transaction_date) "
                + "ORDER BY tx_year, tx_month";

        return query(sql, resultSet -> new MonthlyTotal(
                resultSet.getInt("tx_year"),
                resultSet.getInt("tx_month"),
                resultSet.getBigDecimal("income"),
                resultSet.getBigDecimal("expense")
        ), from, to);
    }

    private List<Transaction> findRecent(int limit, LocalDate from, LocalDate to) {
        String sql = "SELECT t.id, t.category_id, t.amount, t.description, t.transaction_date, t.created_at, "
                + "c.name AS category_name, c.type AS category_type "
                + "FROM transactions t JOIN categories c ON c.id = t.category_id "
                + "WHERE t.transaction_date BETWEEN ? AND ? "
                + "ORDER BY t.transaction_date DESC, t.id DESC LIMIT ?";

        return query(sql, this::toTransaction, from, to, limit);
    }

    private Transaction toTransaction(ResultSet resultSet) throws SQLException {
        Timestamp createdAt = resultSet.getTimestamp("created_at");
        return new Transaction(
                resultSet.getInt("id"),
                resultSet.getInt("category_id"),
                resultSet.getBigDecimal("amount"),
                resultSet.getString("description"),
                resultSet.getDate("transaction_date").toLocalDate(),
                createdAt == null ? null : createdAt.toLocalDateTime(),
                resultSet.getString("category_name"),
                CategoryType.valueOf(resultSet.getString("category_type"))
        );
    }
}
