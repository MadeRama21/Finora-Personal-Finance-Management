package com.finora.util;

import com.finora.model.CategorySummary;
import com.finora.model.DashboardData;
import com.finora.model.MonthlyTotal;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class ReportExcelWriter {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.of("id", "ID"));
    private static final DateTimeFormatter MONTH_FORMATTER =
            DateTimeFormatter.ofPattern("MMM uuuu", Locale.of("id", "ID"));
    private static final DateTimeFormatter CREATED_FORMATTER =
            DateTimeFormatter.ofPattern("dd MMM uuuu HH:mm", Locale.of("id", "ID"));

    private static final String MONEY_FORMAT = "\"Rp\" #,##0";
    private static final String PERCENT_FORMAT = "0%";
    private static final int LAST_COLUMN = 4;

    private ReportExcelWriter() {
    }

    public static void write(Path target, LocalDate from, LocalDate to,
                             DashboardData data, int transactionCount) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             OutputStream out = Files.newOutputStream(target)) {
            Sheet sheet = workbook.createSheet("Laporan");
            Styles styles = new Styles(workbook);

            int row = 0;
            row = titleBlock(sheet, styles, row, from, to);
            row = summaryBlock(sheet, styles, row, data, transactionCount);
            row = categoryBlock(sheet, styles, row, data, data.expense());
            monthlyBlock(sheet, styles, row, data);

            sheet.setColumnWidth(0, 30 * 256);
            for (int column = 1; column <= LAST_COLUMN; column++) {
                sheet.setColumnWidth(column, 18 * 256);
            }

            sheet.setFitToPage(true);
            PrintSetup printSetup = sheet.getPrintSetup();
            printSetup.setLandscape(true);
            printSetup.setFitWidth((short) 1);
            printSetup.setFitHeight((short) 0);
            sheet.setAutobreaks(true);
            sheet.setPrintGridlines(false);

            workbook.write(out);
        }
    }

    private static int titleBlock(Sheet sheet, Styles styles, int row,
                                  LocalDate from, LocalDate to) {
        Row titleRow = sheet.createRow(row);
        titleRow.setHeightInPoints(28);
        Cell title = titleRow.createCell(0);
        title.setCellValue("Laporan Keuangan Finora");
        title.setCellStyle(styles.title);
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, LAST_COLUMN));
        row++;

        row = metaRow(sheet, styles, row, "Periode",
                from.format(DATE_FORMATTER) + " s.d. " + to.format(DATE_FORMATTER));
        row = metaRow(sheet, styles, row, "Dibuat",
                LocalDateTime.now().format(CREATED_FORMATTER));
        return row + 1;
    }

    private static int metaRow(Sheet sheet, Styles styles, int row, String label, String value) {
        Row metaRow = sheet.createRow(row);
        Cell labelCell = metaRow.createCell(0);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(styles.metaLabel);

        Cell valueCell = metaRow.createCell(1);
        valueCell.setCellValue(value);
        valueCell.setCellStyle(styles.meta);
        sheet.addMergedRegion(new CellRangeAddress(row, row, 1, LAST_COLUMN));
        return row + 1;
    }

    private static int summaryBlock(Sheet sheet, Styles styles, int row, DashboardData data,
                                    int transactionCount) {
        row = sectionHeader(sheet, styles, row, "RINGKASAN");
        row = headerRow(sheet, styles, row, "Keterangan", "Nilai");

        BigDecimal income = data.income();
        BigDecimal expense = data.expense();
        BigDecimal net = data.balance();

        row = labelRow(sheet, styles, row, "Total Pemasukan", income, styles.money);
        row = labelRow(sheet, styles, row, "Total Pengeluaran", expense, styles.money);
        row = labelRow(sheet, styles, row, "Saldo Bersih", net, styles.moneyBold, styles.textBold);
        row = percentRow(sheet, styles, row, "Rasio Tabungan", savingsRate(income, net));
        row = textRow(sheet, styles, row, "Jumlah Transaksi",
                String.valueOf(transactionCount), styles.number);
        return row + 1;
    }

    private static int categoryBlock(Sheet sheet, Styles styles, int row, DashboardData data,
                                     BigDecimal totalExpense) {
        row = sectionHeader(sheet, styles, row, "PENGELUARAN PER KATEGORI");
        row = headerRow(sheet, styles, row, "Kategori", "Jumlah", "Porsi");

        List<CategorySummary> categories = data.expenseByCategory();
        if (categories.isEmpty()) {
            row = noteRow(sheet, styles, row, "Tidak ada pengeluaran pada periode ini.", 2);
        }
        for (CategorySummary category : categories) {
            Row tableRow = sheet.createRow(row);
            Cell name = tableRow.createCell(0);
            name.setCellValue(category.categoryName());
            name.setCellStyle(styles.text);

            Cell amount = tableRow.createCell(1);
            amount.setCellValue(category.amount().doubleValue());
            amount.setCellStyle(styles.money);

            Cell share = tableRow.createCell(2);
            share.setCellValue(share(category.amount(), totalExpense));
            share.setCellStyle(styles.percent);
            row++;
        }
        return row + 1;
    }

    private static int monthlyBlock(Sheet sheet, Styles styles, int row, DashboardData data) {
        row = sectionHeader(sheet, styles, row, "PERBANDINGAN BULANAN");
        row = headerRow(sheet, styles, row, "Bulan", "Pemasukan", "Pengeluaran", "Bersih",
                "Rasio Tabungan");

        List<MonthlyTotal> totals = data.monthlyTotals();
        if (totals.isEmpty()) {
            return noteRow(sheet, styles, row, "Tidak ada data bulanan pada periode ini.", 4);
        }
        for (MonthlyTotal total : totals) {
            BigDecimal monthNet = total.income().subtract(total.expense());
            Row tableRow = sheet.createRow(row);

            Cell month = tableRow.createCell(0);
            month.setCellValue(YearMonth.of(total.year(), total.month()).format(MONTH_FORMATTER));
            month.setCellStyle(styles.text);

            moneyCell(tableRow, 1, total.income(), styles.money);
            moneyCell(tableRow, 2, total.expense(), styles.money);
            moneyCell(tableRow, 3, monthNet, styles.moneyBold);

            Cell savings = tableRow.createCell(4);
            savings.setCellValue(savingsRate(total.income(), monthNet));
            savings.setCellStyle(styles.percent);
            row++;
        }
        return row;
    }

    private static int sectionHeader(Sheet sheet, Styles styles, int row, String text) {
        Row headerRow = sheet.createRow(row);
        Cell cell = headerRow.createCell(0);
        cell.setCellValue(text);
        cell.setCellStyle(styles.section);
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, LAST_COLUMN));
        headerRow.setHeightInPoints(20);
        return row + 1;
    }

    private static int headerRow(Sheet sheet, Styles styles, int row, String... labels) {
        Row headerRow = sheet.createRow(row);
        for (int column = 0; column < labels.length; column++) {
            Cell cell = headerRow.createCell(column);
            cell.setCellValue(labels[column]);
            cell.setCellStyle(column == 0 ? styles.tableHeader : styles.tableHeaderRight);
        }
        return row + 1;
    }

    private static int labelRow(Sheet sheet, Styles styles, int row, String label,
                                BigDecimal value, CellStyle moneyStyle) {
        return labelRow(sheet, styles, row, label, value, moneyStyle, styles.text);
    }

    private static int labelRow(Sheet sheet, Styles styles, int row, String label,
                                BigDecimal value, CellStyle moneyStyle, CellStyle labelStyle) {
        Row tableRow = sheet.createRow(row);
        Cell labelCell = tableRow.createCell(0);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(labelStyle);
        moneyCell(tableRow, 1, value, moneyStyle);
        return row + 1;
    }

    private static int percentRow(Sheet sheet, Styles styles, int row, String label, double value) {
        Row tableRow = sheet.createRow(row);
        Cell labelCell = tableRow.createCell(0);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(styles.text);

        Cell valueCell = tableRow.createCell(1);
        valueCell.setCellValue(value);
        valueCell.setCellStyle(styles.percent);
        return row + 1;
    }

    private static int textRow(Sheet sheet, Styles styles, int row, String label, String value,
                               CellStyle valueStyle) {
        Row tableRow = sheet.createRow(row);
        Cell labelCell = tableRow.createCell(0);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(styles.text);

        Cell valueCell = tableRow.createCell(1);
        valueCell.setCellValue(value);
        valueCell.setCellStyle(valueStyle);
        return row + 1;
    }

    private static int noteRow(Sheet sheet, Styles styles, int row, String text, int lastColumn) {
        Row noteRow = sheet.createRow(row);
        Cell cell = noteRow.createCell(0);
        cell.setCellValue(text);
        cell.setCellStyle(styles.note);
        sheet.addMergedRegion(new CellRangeAddress(row, row, 0, lastColumn));
        return row + 1;
    }

    private static void moneyCell(Row tableRow, int column, BigDecimal value, CellStyle style) {
        // Excel stores numbers as double. Report values are display-only, so 2 decimals stay exact.
        Cell cell = tableRow.createCell(column);
        cell.setCellValue(value.doubleValue());
        cell.setCellStyle(style);
    }

    private static double share(BigDecimal value, BigDecimal total) {
        if (total == null || total.signum() <= 0) {
            return 0;
        }
        return value.divide(total, 4, RoundingMode.HALF_UP).doubleValue();
    }

    private static double savingsRate(BigDecimal income, BigDecimal net) {
        if (income == null || income.signum() <= 0) {
            return 0;
        }
        return net.divide(income, 4, RoundingMode.HALF_UP).doubleValue();
    }

    private static final class Styles {

        private final CellStyle title;
        private final CellStyle metaLabel;
        private final CellStyle meta;
        private final CellStyle section;
        private final CellStyle tableHeader;
        private final CellStyle tableHeaderRight;
        private final CellStyle text;
        private final CellStyle textBold;
        private final CellStyle money;
        private final CellStyle moneyBold;
        private final CellStyle percent;
        private final CellStyle number;
        private final CellStyle note;

        private Styles(XSSFWorkbook workbook) {
            Font titleFont = font(workbook, 16, true, IndexedColors.BLACK);
            Font boldFont = font(workbook, 11, true, IndexedColors.BLACK);
            Font bodyFont = font(workbook, 11, false, IndexedColors.BLACK);
            Font mutedFont = font(workbook, 10, false, IndexedColors.GREY_50_PERCENT);
            Font sectionFont = font(workbook, 11, true, IndexedColors.WHITE);

            short moneyFormat = workbook.createDataFormat().getFormat(MONEY_FORMAT);
            short percentFormat = workbook.createDataFormat().getFormat(PERCENT_FORMAT);

            title = workbook.createCellStyle();
            title.setFont(titleFont);

            metaLabel = workbook.createCellStyle();
            metaLabel.setFont(mutedFont);

            meta = workbook.createCellStyle();
            meta.setFont(bodyFont);

            section = workbook.createCellStyle();
            section.setFont(sectionFont);
            section.setFillForegroundColor(IndexedColors.BLACK.getIndex());
            section.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            section.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);

            tableHeader = borderedHeader(workbook, boldFont, HorizontalAlignment.LEFT);
            tableHeaderRight = borderedHeader(workbook, boldFont, HorizontalAlignment.RIGHT);

            text = borderedBody(workbook, bodyFont);
            textBold = borderedBody(workbook, boldFont);

            money = borderedBody(workbook, bodyFont);
            money.setDataFormat(moneyFormat);
            money.setAlignment(HorizontalAlignment.RIGHT);

            moneyBold = borderedBody(workbook, boldFont);
            moneyBold.setDataFormat(moneyFormat);
            moneyBold.setAlignment(HorizontalAlignment.RIGHT);

            percent = borderedBody(workbook, bodyFont);
            percent.setDataFormat(percentFormat);
            percent.setAlignment(HorizontalAlignment.RIGHT);

            number = borderedBody(workbook, bodyFont);
            number.setAlignment(HorizontalAlignment.RIGHT);

            note = workbook.createCellStyle();
            note.setFont(mutedFont);
        }

        private static Font font(XSSFWorkbook workbook, int size, boolean bold, IndexedColors color) {
            Font font = workbook.createFont();
            font.setFontName("Segoe UI");
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            font.setColor(color.getIndex());
            return font;
        }

        private static CellStyle borderedHeader(XSSFWorkbook workbook, Font font,
                                                HorizontalAlignment alignment) {
            CellStyle style = borderedBody(workbook, font);
            style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            style.setAlignment(alignment);
            return style;
        }

        private static CellStyle borderedBody(XSSFWorkbook workbook, Font font) {
            CellStyle style = workbook.createCellStyle();
            style.setFont(font);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            return style;
        }
    }
}
