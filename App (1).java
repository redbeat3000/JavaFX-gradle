package stocktracker;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import yahoofinance.YahooFinance;
import yahoofinance.Stock;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedList;
import java.util.Queue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class App extends Application {

    // Record to hold a single price snapshot
    static class StockEntry {
        private final BigDecimal price;
        private final LocalDateTime timestamp;

        public StockEntry(BigDecimal price, LocalDateTime timestamp) {
            this.price = price;
            this.timestamp = timestamp;
        }

        public BigDecimal getPrice() { return price; }
        public LocalDateTime getTimestamp() { return timestamp; }

        @Override
        public String toString() {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            return String.format("^DJI | Price: $%s | Time: %s",
                    price.toPlainString(), timestamp.format(fmt));
        }
    }

    // Shared queue storing all price snapshots
    private static final Queue<StockEntry> priceQueue = new LinkedList<>();

    // Dow Jones Industrial Average ticker symbol on Yahoo Finance
    private static final String DJIA_SYMBOL = "^DJI";

    // Increments each query — used as the x-axis tick
    private final AtomicInteger tickCounter = new AtomicInteger(0);

    // JavaFX chart series (updated on the FX Application Thread)
    private XYChart.Series<Number, Number> series;

    // Status label showing latest price & queue size
    private Text statusLabel;

    private ScheduledExecutorService scheduler;

    // ── JavaFX lifecycle ──────────────────────────────────────────────────────

    @Override
    public void start(Stage stage) {
        stage.setTitle("DJIA Live Price Tracker");

        // X axis: query number
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel("Query #");
        xAxis.setForceZeroInRange(false);
        xAxis.setTickUnit(1);

        // Y axis: stock price in USD
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Price (USD)");
        yAxis.setForceZeroInRange(false);

        // Line chart
        LineChart<Number, Number> lineChart = new LineChart<>(xAxis, yAxis);
        lineChart.setTitle("Dow Jones Industrial Average  (^DJI)  — updated every 5 s");
        lineChart.setAnimated(false);   // must be false for live data updates
        lineChart.setCreateSymbols(true);

        series = new XYChart.Series<>();
        series.setName("^DJI Price");
        lineChart.getData().add(series);

        // Status label beneath the chart
        statusLabel = new Text("Waiting for first quote...");

        VBox root = new VBox(8, lineChart, statusLabel);
        root.setStyle("-fx-padding: 12; -fx-background-color: #f5f5f5;");

        stage.setScene(new Scene(root, 860, 520));
        stage.show();

        startPolling();
    }

    @Override
    public void stop() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }

    // ── Background polling ────────────────────────────────────────────────────

    private void startPolling() {
        // Daemon thread so it dies automatically when the window is closed
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "djia-poller");
            t.setDaemon(true);
            return t;
        });

        scheduler.scheduleAtFixedRate(() -> {
            try {
                Stock djia = YahooFinance.get(DJIA_SYMBOL);

                if (djia == null || djia.getQuote() == null) {
                    System.err.println("Warning: could not retrieve quote for " + DJIA_SYMBOL);
                    return;
                }

                BigDecimal price = djia.getQuote().getPrice();
                LocalDateTime timestamp = LocalDateTime.now();

                // Store in queue
                StockEntry entry = new StockEntry(price, timestamp);
                priceQueue.add(entry);
                System.out.println(entry);

                int tick = tickCounter.incrementAndGet();

                // All JavaFX UI updates must happen on the Application Thread
                Platform.runLater(() -> {
                    // Add new data point to the chart
                    series.getData().add(new XYChart.Data<>(tick, price.doubleValue()));

                    // Update status label
                    DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm:ss");
                    statusLabel.setText(String.format(
                            "Latest:  $%s   |   %s   |   Queue size: %d",
                            price.toPlainString(),
                            timestamp.format(fmt),
                            priceQueue.size()
                    ));
                });

            } catch (IOException e) {
                System.err.println("Error fetching stock data: " + e.getMessage());
            }
        }, 0, 5, TimeUnit.SECONDS);
    }

    // ── Entry point ───────────────────────────────────────────────────────────

    public static void main(String[] args) {
        launch(args);
    }
}
