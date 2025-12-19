package ua.poloz;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.poloz.config.AppConfig;
import ua.poloz.orderbook.OrderBook;
import ua.poloz.websocket.WhiteBitWebSocketClient;

import java.net.URI;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * WhiteBIT Order Book Service - Main Entry Point
 *
 * Цей сервіс підписується на оновлення стакану (depth) біржі WhiteBIT через WebSocket API
 * та підтримує актуальний кеш в пам'яті з періодичним виведенням в лог.
 *
 * Архітектура:
 * ┌─────────────────────────────────────────────────────────────────────┐
 * │                        Main (цей клас)                              │
 * │  - Ініціалізація всіх компонентів                                  │
 * │  - Scheduler для періодичного логування                            │
 * │  - Graceful shutdown                                                │
 * └────────────────┬────────────────────────────────┬───────────────────┘
 *                  │                                │
 *       ┌──────────▼──────────┐          ┌─────────▼──────────────┐
 *       │   AppConfig         │          │ WhiteBitWebSocketClient│
 *       │ (config.properties) │          │  - WebSocket підключення│
 *       │  - market           │          │  - Підписка на depth   │
 *       │  - log interval     │          │  - Ping/Pong           │
 *       │  - depth limit      │          │  - Обробка повідомлень │
 *       └─────────────────────┘          └──────────┬──────────────┘
 *                                                    │
 *                                          updates   │
 *                                                    ▼
 *                                        ┌──────────────────────┐
 *                                        │    OrderBook         │
 *                                        │  - In-memory кеш     │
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
 *
 * Алгоритм роботи:
 * 1. Завантаження конфігурації з config.properties
 * 2. Створення OrderBook для зберігання стакану
 * 3. Підключення до WhiteBIT WebSocket (wss://api.whitebit.com/ws)
 * 4. Підписка на depth updates для вказаного маркету (BTC_USDT)
 * 5. Отримання initial snapshot та real-time updates
 * 6. Періодичний вивід top N рівнів кожні X секунд
 * 7. Graceful shutdown при Ctrl+C
 *
 * Вимоги:
 * - Java 21+
 * - Без веб-фреймворків (Spring/Quarkus/Micronaut)
 * - Легковісні бібліотеки: Java-WebSocket, Gson, SLF4J
 *
 * @author WhiteBIT Test Task
 * @version 1.0
 */
public class Main {
    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        logger.info("Starting WhiteBIT Order Book Service...");

        try {
            // Load configuration
            AppConfig config = new AppConfig("config.properties");
            logger.info("Configuration loaded: Market={}, LogInterval={}s, Depth={}",
                    config.getMarket(), config.getLogIntervalSeconds(), config.getOrderBookDepth());

            // Create order book
            OrderBook orderBook = new OrderBook(config.getMarket(), config.getOrderBookDepth());

            // Create WebSocket client
            URI serverUri = new URI(config.getWebSocketUrl());
            WhiteBitWebSocketClient wsClient = new WhiteBitWebSocketClient(
                    serverUri,
                    config.getMarket(),
                    orderBook,
                    config.getPingIntervalSeconds()
            );

            // Connect to WebSocket
            logger.info("Connecting to WhiteBIT WebSocket: {}", config.getWebSocketUrl());
            wsClient.connectBlocking();

            // Schedule periodic order book logging
            ScheduledExecutorService logScheduler = Executors.newScheduledThreadPool(1);
            logScheduler.scheduleAtFixedRate(
                    orderBook::logOrderBook,
                    config.getLogIntervalSeconds(),
                    config.getLogIntervalSeconds(),
                    TimeUnit.SECONDS
            );

            // Add shutdown hook
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("Shutting down...");
                wsClient.shutdown();
                logScheduler.shutdownNow();
                logger.info("Service stopped");
            }));

            logger.info("Service is running. Press Ctrl+C to stop.");

            // Keep main thread alive
            Thread.currentThread().join();

        } catch (Exception e) {
            logger.error("Fatal error occurred", e);
            System.exit(1);
        }
    }
}