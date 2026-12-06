package com.finora.controller;

import com.finora.dao.TransactionDao;
import com.finora.model.CategorySummary;
import com.finora.model.DashboardData;
import com.finora.model.MonthlyTotal;
import com.finora.util.ChartPalette;
import com.finora.util.CurrencyFormatter;
import com.finora.util.DialogStyles;
import com.finora.util.ReportExcelWriter;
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
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public class ReportsController {

    private static final DateTimeFormatter MONTH_FORMATTER =
            DateTimeFormatter.ofPattern("MMM uuuu", Locale.of("id", "ID"));
    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.of("id", "ID"));
    private static final int CHART_MONTHS = 12;
    private static final LocalDate ALL_TIME_START = LocalDate.of(1970, 1, 1);

    private final TransactionDao transactionDao = new TransactionDao();
    private final ObservableList<MonthlyTotal> monthlyTotals = FXCollections.observableArrayList();

    private ReportData currentReport;
    private LocalDate currentFrom;
    private LocalDate currentTo;
    private RangeMode rangeMode = RangeMode.YEAR;
    private boolean updatingRange;

    @FXML
    private Button allPreset;

    @FXML
    private Button monthPreset;

    @FXML
    private Button yearPreset;

    @FXML
    private BarChart<String, Number> monthlyChart;

    @FXML
    private Button exportButton;

    @FXML
    private PieChart categoryChart;

    @FXML
    private VBox categoryLegend;

    @FXML
    private DatePicker dateFrom;

    @FXML
    private DatePicker dateTo;

    @FXML
    private Label expenseLabel;

    @FXML
    private Label incomeLabel;

    @FXML
    private TableColumn<MonthlyTotal, String> monthlyExpenseColumn;

    @FXML
    private TableColumn<MonthlyTotal, String> monthlyIncomeColumn;

    @FXML
    private TableColumn<MonthlyTotal, String> monthlyMonthColumn;

    @FXML
    private TableColumn<MonthlyTotal, String> monthlyNetColumn;

    @FXML
    private TableColumn<MonthlyTotal, String> monthlySavingsColumn;

    @FXML
    private TableView<MonthlyTotal> monthlyTable;

    @FXML
    private Label netLabel;

    @FXML
    private Label savingsLabel;

    @FXML
    private Label statusLabel;

    @FXML
    private void initialize() {
        monthlyMonthColumn.setCellValueFactory(cell -> new SimpleStringProperty(
                YearMonth.of(cell.getValue().year(), cell.getValue().month()).format(MONTH_FORMATTER)));
        monthlyIncomeColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(CurrencyFormatter.format(cell.getValue().income())));
        monthlyExpenseColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(CurrencyFormatter.format(cell.getValue().expense())));
        monthlyNetColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(CurrencyFormatter.format(netOf(cell.getValue()))));
        monthlySavingsColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(savingsRate(cell.getValue().income(), netOf(cell.getValue()))));

        monthlyNetColumn.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("amount-income", "amount-expense");
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                setText(item);
                MonthlyTotal total = getTableRow() == null ? null : (MonthlyTotal) getTableRow().getItem();
                getStyleClass().add(netOf(total).compareTo(BigDecimal.ZERO) < 0
                        ? "amount-expense" : "amount-income");
            }
        });

        monthlyTable.setItems(monthlyTotals);
        monthlyTable.setPlaceholder(new Label("Tidak ada data bulanan untuk periode ini."));

        LocalDate today = LocalDate.now();
        updatingRange = true;
        try {
            dateFrom.setValue(LocalDate.of(today.getYear(), 1, 1));
            dateTo.setValue(today);
        } finally {
            updatingRange = false;
        }
        updatePresetStyles();

        reload();
    }

    public void reload() {
        LocalDate from = effectiveFrom();
        LocalDate to = effectiveTo();

        currentReport = null;
        exportButton.setDisable(true);
        statusLabel.setText("Memuat laporan...");

        Task<ReportData> task = new Task<>() {
            @Override
            protected ReportData call() throws SQLException {
                return new ReportData(
                        transactionDao.getDashboardData(from, to, 0),
                        transactionDao.countTransactions(from, to)
                );
            }
        };
        task.setOnSucceeded(event -> render(task.getValue(), from, to));
        task.setOnFailed(event -> {
            statusLabel.setText("Gagal memuat laporan.");
            showError("Kesalahan Basis Data", "Gagal memuat laporan: " + message(task.getException()));
        });

        Thread thread = new Thread(task, "finora-load-report");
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
        applyRange(RangeMode.YEAR);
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

    @FXML
    private void exportExcel() {
        if (currentReport == null) {
            showWarning("Laporan Belum Siap", "Tunggu laporan selesai dimuat.");
            return;
        }
        if (currentReport.transactionCount() == 0) {
            showWarning("Tidak Ada Transaksi", "Tidak ada transaksi pada periode ini.");
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Simpan Laporan");
        chooser.setInitialFileName(defaultFileName());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Workbook (*.xlsx)", "*.xlsx"));

        File file = chooser.showSaveDialog(exportButton.getScene().getWindow());
        if (file == null) {
            return;
        }

        Path target = withXlsxExtension(file.toPath());
        LocalDate[] range = exportRange();
        try {
            ReportExcelWriter.write(target, range[0], range[1],
                    currentReport.dashboard(), currentReport.transactionCount());
            showAlert(Alert.AlertType.INFORMATION, "Laporan Diunduh", "File disimpan ke: " + target);
        } catch (IOException exception) {
            showError("Gagal Menyimpan", "Gagal menyimpan laporan: " + message(exception));
        }
    }

    private String defaultFileName() {
        LocalDate[] range = exportRange();
        YearMonth fromMonth = YearMonth.from(range[0]);
        YearMonth toMonth = YearMonth.from(range[1]);
        String suffix = fromMonth.equals(toMonth)
                ? fromMonth.toString()
                : fromMonth + "_" + toMonth;
        return "Laporan-Finora-" + suffix + ".xlsx";
    }

    /**
     * "Semua" starts at 1970, so the export uses the months that actually hold data.
     */
    private LocalDate[] exportRange() {
        if (rangeMode != RangeMode.ALL || currentReport == null) {
            return new LocalDate[]{currentFrom, currentTo};
        }
        List<MonthlyTotal> totals = currentReport.dashboard().monthlyTotals();
        if (totals.isEmpty()) {
            return new LocalDate[]{currentFrom, currentTo};
        }
        MonthlyTotal first = totals.get(0);
        MonthlyTotal last = totals.get(totals.size() - 1);
        return new LocalDate[]{
                YearMonth.of(first.year(), first.month()).atDay(1),
                YearMonth.of(last.year(), last.month()).atEndOfMonth()
        };
    }

    private Path withXlsxExtension(Path path) {
        String fileName = path.getFileName().toString();
        return fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")
                ? path
                : path.resolveSibling(fileName + ".xlsx");
    }

    private void render(ReportData data, LocalDate from, LocalDate to) {
        currentReport = data;
        currentFrom = from;
        currentTo = to;
        exportButton.setDisable(false);

        DashboardData dashboard = data.dashboard();
        BigDecimal income = dashboard.income();
        BigDecimal expense = dashboard.expense();
        BigDecimal net = dashboard.balance();

        incomeLabel.setText(CurrencyFormatter.format(income));
        expenseLabel.setText(CurrencyFormatter.format(expense));
        netLabel.setText(CurrencyFormatter.format(net));
        netLabel.getStyleClass().removeAll("amount-income", "amount-expense");
        netLabel.getStyleClass().add(net.compareTo(BigDecimal.ZERO) < 0 ? "amount-expense" : "amount-income");
        savingsLabel.setText(savingsRate(income, net));

        statusLabel.setText((rangeMode == RangeMode.ALL
                ? "Semua transaksi, semua waktu"
                : "Periode: " + from.format(DATE_FORMATTER) + " – " + to.format(DATE_FORMATTER))
                + "  •  " + data.transactionCount() + " transaksi");

        renderMonthlyChart(dashboard.monthlyTotals());
        renderCategoryChart(dashboard.expenseByCategory(), expense);
        monthlyTotals.setAll(dashboard.monthlyTotals());
    }

    private void renderMonthlyChart(List<MonthlyTotal> totals) {
        List<MonthlyTotal> visible = totals.size() > CHART_MONTHS
                ? totals.subList(totals.size() - CHART_MONTHS, totals.size())
                : totals;
        monthlyChart.setTitle(visible.size() < totals.size()
                ? "Tren " + CHART_MONTHS + " Bulan Terakhir"
                : "Pemasukan vs Pengeluaran Bulanan");

        XYChart.Series<String, Number> incomeSeries = new XYChart.Series<>();
        incomeSeries.setName("Pemasukan");
        XYChart.Series<String, Number> expenseSeries = new XYChart.Series<>();
        expenseSeries.setName("Pengeluaran");

        for (MonthlyTotal total : visible) {
            String label = YearMonth.of(total.year(), total.month()).format(MONTH_FORMATTER);
            incomeSeries.getData().add(new XYChart.Data<>(label, total.income().doubleValue()));
            expenseSeries.getData().add(new XYChart.Data<>(label, total.expense().doubleValue()));
        }
        monthlyChart.getData().setAll(List.of(incomeSeries, expenseSeries));
        ChartPalette.colorMonthly(incomeSeries, expenseSeries);
    }

    private void renderCategoryChart(List<CategorySummary> summaries, BigDecimal total) {
        ObservableList<PieChart.Data> pieData = FXCollections.observableArrayList();
        List<BigDecimal> amounts = new java.util.ArrayList<>();

        for (CategorySummary summary : summaries) {
            pieData.add(new PieChart.Data(summary.categoryName(), summary.amount().doubleValue()));
            amounts.add(summary.amount());
        }
        categoryChart.setData(pieData);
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

        categoryLegend.getChildren().clear();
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
            categoryLegend.getChildren().add(row);
        }
    }

    private String percentText(BigDecimal part, BigDecimal whole) {
        if (whole == null || whole.signum() == 0) {
            return "0%";
        }
        return part.multiply(BigDecimal.valueOf(100)).divide(whole, 0, RoundingMode.HALF_UP) + "%";
    }

    private BigDecimal netOf(MonthlyTotal total) {
        if (total == null) {
            return BigDecimal.ZERO;
        }
        return total.income().subtract(total.expense());
    }

    private String savingsRate(BigDecimal income, BigDecimal net) {
        if (income == null || income.compareTo(BigDecimal.ZERO) <= 0) {
            return "—";
        }
        return net.multiply(BigDecimal.valueOf(100))
                .divide(income, 0, RoundingMode.HALF_UP) + "%";
    }

    private LocalDate effectiveFrom() {
        if (rangeMode == RangeMode.ALL) {
            return ALL_TIME_START;
        }
        LocalDate selected = dateFrom.getValue();
        return selected != null ? selected : LocalDate.of(Year.now().getValue(), 1, 1);
    }

    private LocalDate effectiveTo() {
        LocalDate selected = dateTo.getValue();
        return selected != null ? selected : LocalDate.now();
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

    private record ReportData(DashboardData dashboard, int transactionCount) {
    }

    private enum RangeMode {
        MONTH,
        YEAR,
        ALL,
        CUSTOM
    }
}
