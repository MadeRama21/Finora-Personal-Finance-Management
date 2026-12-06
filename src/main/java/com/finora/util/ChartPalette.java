package com.finora.util;

import javafx.collections.ObservableList;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;

/**
 * Pins chart colors to the Finora palette. Chart series receive a rotating
 * default-color class from JavaFX, so the color index shifts after each refresh.
 * Setting the color on the node keeps the palette stable.
 */
public final class ChartPalette {

    private static final String INCOME_BAR = "-fx-bar-fill: #141413;";
    private static final String EXPENSE_BAR = "-fx-bar-fill: #CF4500;";
    private static final String[] PIE_COLORS = {
            "#141413",
            "#CF4500",
            "#9A3A0A",
            "#F37338",
            "#696969",
            "#D1CDC7"
    };

    private ChartPalette() {
    }

    public static String pieColor(int index) {
        return PIE_COLORS[index % PIE_COLORS.length];
    }

    public static void colorMonthly(XYChart.Series<String, Number> income, XYChart.Series<String, Number> expense) {
        apply(income, INCOME_BAR);
        apply(expense, EXPENSE_BAR);
    }

    public static void colorSlices(ObservableList<PieChart.Data> data) {
        for (int i = 0; i < data.size(); i++) {
            PieChart.Data slice = data.get(i);
            String style = "-fx-pie-color: " + pieColor(i) + ";";
            if (slice.getNode() != null) {
                slice.getNode().setStyle(style);
            } else {
                slice.nodeProperty().addListener((observable, oldNode, node) -> {
                    if (node != null) {
                        node.setStyle(style);
                    }
                });
            }
        }
    }

    private static void apply(XYChart.Series<String, Number> series, String style) {
        for (XYChart.Data<String, Number> data : series.getData()) {
            if (data.getNode() != null) {
                data.getNode().setStyle(style);
            } else {
                data.nodeProperty().addListener((observable, oldNode, node) -> {
                    if (node != null) {
                        node.setStyle(style);
                    }
                });
            }
        }
    }
}
