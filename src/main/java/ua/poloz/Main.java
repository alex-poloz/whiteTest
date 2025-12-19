package ua.poloz;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.poloz.config.AppConfig;
import ua.poloz.orderbook.OrderBook;
import ua.poloz.websocket.WhiteBitWebSocketClient;

import java.net.URI;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static java.util.concurrent.Executors.newScheduledThreadPool;

/**
 * WhiteBIT Order Book Service - Main Entry Point
 * <p>
 * This service subscribes to order book (depth) updates from WhiteBIT exchange via WebSocket API
 * and maintains an up-to-date in-memory cache with periodic logging.
 * <p>
 * Architecture:
 * ┌─────────────────────────────────────────────────────────────────────┐
 * │                        Main (this class)                            │
 * │  - Component initialization                                         │
 * │  - Scheduler for periodic logging                                   │
 * │  - Graceful shutdown                                                │
 * └────────────────┬────────────────────────────────┬───────────────────┘
 *                  │                                │
 *       ┌──────────▼──────────┐          ┌─────────▼──────────────┐
 *       │   AppConfig         │          │ WhiteBitWebSocketClient│
 *       │ (config.properties) │          │  - WebSocket connection │
 *       │  - market           │          │  - Depth subscription  │
 *       │  - log interval     │          │  - Ping/Pong           │
 *       │  - depth limit      │          │  - Message processing  │
 *       └─────────────────────┘          └──────────┬──────────────┘
 *                                                    │
 *                                          updates   │
 *                                                    ▼
 *                                        ┌──────────────────────┐
 *                                        │    OrderBook         │
 *                                        │  - In-memory cache   │
 *                                        │  - ConcurrentSkipList│
 *                                        │  - processSnapshot() │
 *                                        │  - processUpdate()   │
 *                                        │  - logOrderBook()    │
 *                                        └──────────┬───────────┘
 *                                                   │
 *                                        contains   │
 *                                                   ▼
 *                                        ┌──────────────────────┐
 *                                        │   PriceLevel         │
 *                                        │  - timestamp         │
 *                                        │  - type (bid/ask)    │
 *                                        │  - price             │
 *                                        │  - amount            │
 *                                        └──────────────────────┘
 * <p>
 * Workflow:
 * 1. Load configuration from config.properties
 * 2. Create OrderBook for storing the order book state
 * 3. Connect to WhiteBIT WebSocket (wss://api.whitebit.com/ws)
 * 4. Subscribe to depth updates for the specified market (BTC_USDT)
 * 5. Receive initial snapshot and real-time updates
 * 6. Periodically log top N levels every X seconds
 * 7. Graceful shutdown on Ctrl+C
 * <p>
 * Requirements:
 * - Java 21+
 * - No web frameworks (Spring/Quarkus/Micronaut)
 * - Lightweight libraries: Java-WebSocket, Gson, SLF4J
 *
 * @author Oleksandr Polozov
 * @version 1.0
 */
public class Main {
    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    @SuppressWarnings("resource") // Scheduler is intentionally managed via shutdown hook, not try-with-resources
    public static void main(String[] args) {
        logger.info("Starting WhiteBIT Order Book Service...");

        // Declare resources that need to be closed
        WhiteBitWebSocketClient wsClient = null;
        ScheduledExecutorService logScheduler = null;

        try {
            // Load configuration
            AppConfig config = new AppConfig("config.properties");
            logger.info("Configuration loaded: Market={}, LogInterval={}s, Depth={}",
                    config.getMarket(), config.getLogIntervalSeconds(), config.getOrderBookDepth());

            // Create order book
            OrderBook orderBook = new OrderBook(config.getMarket(), config.getOrderBookDepth());

            // Create WebSocket client
            URI serverUri = new URI(config.getWebSocketUrl());
            wsClient = new WhiteBitWebSocketClient(
                    serverUri,
                    config.getMarket(),
                    orderBook,
                    config.getPingIntervalSeconds()
            );

            // Connect to WebSocket
            logger.info("Connecting to WhiteBIT WebSocket: {}", config.getWebSocketUrl());
            wsClient.connectBlocking();

            // Schedule periodic order book logging
            // Note: Scheduler is intentionally not used with try-with-resources as it needs to run
            // until program termination and is properly closed via shutdown hook
            logScheduler = newScheduledThreadPool(1);
            logScheduler.scheduleAtFixedRate(
                    orderBook::logOrderBook,
                    config.getLogIntervalSeconds(),
                    config.getLogIntervalSeconds(),
                    TimeUnit.SECONDS
            );

            // Store references for shutdown hook (must be effectively final)
            final WhiteBitWebSocketClient finalWsClient = wsClient;
            final ScheduledExecutorService finalLogScheduler = logScheduler;

            // Add shutdown hook
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("Shutting down...");
                finalWsClient.shutdown();
                finalLogScheduler.shutdownNow();
                try {
                    if (!finalLogScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                        logger.warn("LogScheduler did not terminate gracefully");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                logger.info("Service stopped");
            }));

            logger.info("Service is running. Press Ctrl+C to stop.");

            // Keep main thread alive
            Thread.currentThread().join();

        } catch (Exception e) {
            logger.error("Fatal error occurred", e);
            // Cleanup resources on error
            if (wsClient != null) {
                wsClient.shutdown();
            }
            if (logScheduler != null) {
                logScheduler.shutdownNow();
            }
            System.exit(1);
        }
    }
}