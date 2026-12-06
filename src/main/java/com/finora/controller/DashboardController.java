package com.finora.controller;

import com.finora.dao.TransactionDao;
import com.finora.model.CategorySummary;
import com.finora.model.DashboardData;
import com.finora.model.MonthlyTotal;
import com.finora.model.Transaction;
import com.finora.util.ChartPalette;
import com.finora.util.CurrencyFormatter;
import com.finora.util.DialogStyles;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DashboardController {

    private static final int RECENT_LIMIT = 6;
    private static final int TREND_MONTHS = 6;
    private static final LocalDate ALL_TIME_START = LocalDate.of(1970, 1, 1);
    private static final DateTimeFormatter MONTH_FORMATTER =
            DateTimeFormatter.ofPattern("MMM uuuu", Locale.of("id", "ID"));
    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.of("id", "ID"));

    private final TransactionDao transactionDao = new TransactionDao();
    private final ObservableList<Transaction> recentTransactions = FXCollections.observableArrayList();

    private RangeMode rangeMode = RangeMode.MONTH;
    private boolean updatingRange;

    @FXML
    private Button allPreset;

    @FXML
    private Button monthPreset;

    @FXML
    private Button yearPreset;

    @FXML
    private Label expenseCaption;

    @FXML
    private Label incomeCaption;

    @FXML
    private BarChart<String, Number> incomeExpenseChart;

    @FXML
    private PieChart expenseChart;

    @FXML
    private VBox expenseLegend;

    @FXML
    private DatePicker dateFrom;

    @FXML
    private DatePicker dateTo;

    @FXML
    private Label balanceLabel;

    @FXML
    private Label expenseLabel;

    @FXML
    private Label incomeLabel;

    @FXML
    private TableColumn<Transaction, String> recentAmountColumn;

    @FXML
    private TableColumn<Transaction, String> recentCategoryColumn;

    @FXML
    private TableColumn<Transaction, String> recentDateColumn;

    @FXML
    private TableColumn<Transaction, String> recentDescriptionColumn;

    @FXML
    private TableView<Transaction> recentTable;

    @FXML
    private Label statusLabel;

    @FXML
    private void initialize() {
        recentDateColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(cell.getValue().getTransactionDate().format(DATE_FORMATTER)));
        recentDescriptionColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(cell.getValue().getDescription() == null
                        ? "—" : cell.getValue().getDescription()));
        recentCategoryColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(cell.getValue().getCategoryName()));
        recentAmountColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(CurrencyFormatter.format(cell.getValue().getAmount())));
        recentAmountColumn.setCellFactory(column -> {
            TableCell<Transaction, String> cell = new TableCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty ? null : item);
                }
            };
            cell.getStyleClass().add("align-right");
            return cell;
        });

        recentTable.setItems(recentTransactions);
        recentTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        recentTable.setPlaceholder(new Label("Tidak ada transaksi untuk periode ini."));

        LocalDate today = LocalDate.now();
        updatingRange = true;
        try {
            dateFrom.setValue(today.withDayOfMonth(1));
            dateTo.setValue(today);
        } finally {
            updatingRange = false;
        }
        updatePresetStyles();
    }

    public void reload() {
        LocalDate from = effectiveFrom();
        LocalDate to = effectiveTo();

        statusLabel.setText("Memuat ringkasan...");

        Task<Loaded> task = new Task<>() {
            @Override
            protected Loaded call() throws SQLException {
                YearMonth period = YearMonth.from(to);
                return new Loaded(
                        transactionDao.getDashboardData(from, to, RECENT_LIMIT),
                        transactionDao.getMonthlyTotals(period.minusMonths(TREND_MONTHS - 1L).atDay(1), to),
                        transactionDao.getAllTimeBalance());
            }
        };
        task.setOnSucceeded(event -> render(task.getValue(), from, to));
        task.setOnFailed(event -> {
            statusLabel.setText("Gagal memuat data dasbor.");
            showError("Kesalahan Basis Data", "Gagal memuat data dasbor: " + message(task.getException()));
        });

        Thread thread = new Thread(task, "finora-load-dashboard");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void applyFilters() {
        if (updatingRange) {
            return;
        }
        if (dateFrom.getValue() != null && dateTo.getValue() != null
                && dateFrom.getValue().isAfter(dateTo.getValue())) {
            showWarning("Periode Tidak Valid", "Tanggal mulai harus sebelum tanggal akhir.");
            return;
        }
        rangeMode = detectMode();
        updatePresetStyles();
        reload();
    }

    @FXML
    private void clearFilters() {
        applyRange(RangeMode.MONTH);
    }

    @FXML
    private void showThisMonth() {
        applyRange(RangeMode.MONTH);
    }

    @FXML
    private void showThisYear() {
        applyRange(RangeMode.YEAR);
    }

    @FXML
    private void showAllTime() {
        applyRange(RangeMode.ALL);
    }

    private void applyRange(RangeMode mode) {
        LocalDate today = LocalDate.now();
        rangeMode = mode;
        updatingRange = true;
        try {
            switch (mode) {
                case MONTH -> {
                    dateFrom.setValue(today.withDayOfMonth(1));
                    dateTo.setValue(today);
                }
                case YEAR -> {
                    dateFrom.setValue(LocalDate.of(today.getYear(), 1, 1));
                    dateTo.setValue(today);
                }
                case ALL -> {
                    dateFrom.setValue(null);
                    dateTo.setValue(null);
                }
                case CUSTOM -> {
                    // Set by the date pickers themselves.
                }
            }
        } finally {
            updatingRange = false;
        }
        updatePresetStyles();
        reload();
    }

    private RangeMode detectMode() {
        LocalDate from = dateFrom.getValue();
        LocalDate to = dateTo.getValue();
        LocalDate today = LocalDate.now();
        if (from == null && to == null) {
            return RangeMode.ALL;
        }
        if (today.withDayOfMonth(1).equals(from) && today.equals(to)) {
            return RangeMode.MONTH;
        }
        if (LocalDate.of(today.getYear(), 1, 1).equals(from) && today.equals(to)) {
            return RangeMode.YEAR;
        }
        return RangeMode.CUSTOM;
    }

    private void updatePresetStyles() {
        setPresetActive(monthPreset, rangeMode == RangeMode.MONTH);
        setPresetActive(yearPreset, rangeMode == RangeMode.YEAR);
        setPresetActive(allPreset, rangeMode == RangeMode.ALL);
    }

    private void setPresetActive(Button button, boolean active) {
        button.getStyleClass().remove("active");
        if (active) {
            button.getStyleClass().add("active");
        }
    }

    private void render(Loaded loaded, LocalDate from, LocalDate to) {
        DashboardData data = loaded.data();
        balanceLabel.setText(CurrencyFormatter.format(loaded.balance()));
        incomeLabel.setText(CurrencyFormatter.format(data.income()));
        expenseLabel.setText(CurrencyFormatter.format(data.expense()));

        String caption = periodCaption(to);
        incomeCaption.setText(caption);
        expenseCaption.setText(caption);
        statusLabel.setText(rangeMode == RangeMode.ALL
                ? "Semua transaksi, semua waktu"
                : "Periode: " + from.format(DATE_FORMATTER) + " – " + to.format(DATE_FORMATTER));

        renderExpenseChart(data.expenseByCategory(), data.expense());
        renderMonthlyChart(loaded.trend());
        recentTransactions.setAll(data.recentTransactions());
    }

    private String periodCaption(LocalDate to) {
        return switch (rangeMode) {
            case MONTH -> YearMonth.from(to).format(MONTH_FORMATTER);
            case YEAR -> String.valueOf(to.getYear());
            case ALL -> "Semua waktu";
            case CUSTOM -> "Periode pilihan";
        };
    }

    private void renderExpenseChart(List<CategorySummary> summaries, BigDecimal total) {
        ObservableList<PieChart.Data> pieData = FXCollections.observableArrayList();
        List<BigDecimal> amounts = new ArrayList<>();

        for (CategorySummary summary : summaries) {
            pieData.add(new PieChart.Data(summary.categoryName(), summary.amount().doubleValue()));
            amounts.add(summary.amount());
        }
        expenseChart.setData(pieData);
        ChartPalette.colorSlices(pieData);

        for (int i = 0; i < pieData.size(); i++) {
            PieChart.Data slice = pieData.get(i);
            BigDecimal amount = amounts.get(i);
            slice.nodeProperty().addListener((observable, oldNode, node) -> {
                if (node != null) {
                    Tooltip.install(node, new Tooltip(slice.getName() + ": " + CurrencyFormatter.format(amount)));
                }
            });
        }

        renderExpenseLegend(summaries, total);
    }

    private void renderExpenseLegend(List<CategorySummary> summaries, BigDecimal total) {
        expenseLegend.getChildren().clear();
        for (int i = 0; i < summaries.size(); i++) {
            CategorySummary summary = summaries.get(i);
            HBox row = new HBox();
            row.getStyleClass().add("pie-legend-item");

            Region dot = new Region();
            dot.getStyleClass().add("pie-legend-dot");
            dot.setStyle("-fx-background-color: " + ChartPalette.pieColor(i) + ";");

            Label name = new Label(summary.categoryName());
            name.getStyleClass().add("pie-legend-name");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label value = new Label(percentText(summary.amount(), total));
            value.getStyleClass().add("pie-legend-value");

            row.getChildren().addAll(dot, name, spacer, value);
            expenseLegend.getChildren().add(row);
        }
    }

    private String percentText(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() == 0) {
            return "0%";
        }
        return part.multiply(BigDecimal.valueOf(100)).divide(whole, 0, RoundingMode.HALF_UP) + "%";
    }

    private void renderMonthlyChart(List<MonthlyTotal> totals) {
        XYChart.Series<String, Number> incomeSeries = new XYChart.Series<>();
        incomeSeries.setName("Pemasukan");
        XYChart.Series<String, Number> expenseSeries = new XYChart.Series<>();
        expenseSeries.setName("Pengeluaran");

        for (MonthlyTotal total : totals) {
            String label = YearMonth.of(total.year(), total.month()).format(MONTH_FORMATTER);
            incomeSeries.getData().add(new XYChart.Data<>(label, total.income().doubleValue()));
            expenseSeries.getData().add(new XYChart.Data<>(label, total.expense().doubleValue()));
        }
        incomeExpenseChart.getData().setAll(List.of(incomeSeries, expenseSeries));
        ChartPalette.colorMonthly(incomeSeries, expenseSeries);
    }

    private LocalDate effectiveFrom() {
        if (rangeMode == RangeMode.ALL) {
            return ALL_TIME_START;
        }
        LocalDate selected = dateFrom.getValue();
        return selected != null ? selected : LocalDate.now().withDayOfMonth(1);
    }

    private LocalDate effectiveTo() {
        LocalDate selected = dateTo.getValue();
        return selected != null ? selected : LocalDate.now();
    }

    private record Loaded(DashboardData data,
                          List<MonthlyTotal> trend,
                          BigDecimal balance) {
    }

    private enum RangeMode {
        MONTH,
        YEAR,
        ALL,
        CUSTOM
    }

    private String message(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }

    private void showError(String title, String message) {
        showAlert(Alert.AlertType.ERROR, title, message);
    }

    private void showWarning(String title, String message) {
        showAlert(Alert.AlertType.WARNING, title, message);
    }

    private void showAlert(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        DialogStyles.apply(alert.getDialogPane());
        alert.showAndWait();
    }
}
