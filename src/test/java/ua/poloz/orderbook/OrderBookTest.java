package ua.poloz.orderbook;

import ua.poloz.model.PriceLevel;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Простий тест для перевірки роботи OrderBook
 * (Без JUnit, щоб не додавати зайві залежності)
 */
public class OrderBookTest {

    public static void main(String[] args) {
        System.out.println("=== Testing OrderBook ===\n");

        // Create order book
        OrderBook orderBook = new OrderBook("BTC_USDT", 10);
        long timestamp = System.currentTimeMillis();

        // Prepare test data
        List<List<String>> testBids = new ArrayList<>();
        testBids.add(List.of("50000.00", "1.5"));
        testBids.add(List.of("49999.50", "2.3"));
        testBids.add(List.of("49999.00", "0.8"));

        List<List<String>> testAsks = new ArrayList<>();
        testAsks.add(List.of("50001.00", "1.2"));
        testAsks.add(List.of("50001.50", "0.9"));
        testAsks.add(List.of("50002.00", "2.1"));

        // Test 1: Process snapshot
        System.out.println("Test 1: Processing initial snapshot...");
        orderBook.processSnapshot(testBids, testAsks, timestamp);
        orderBook.logOrderBook();

        // Test 2: Process update (modify existing level)
        System.out.println("\nTest 2: Updating existing bid level...");
        List<List<String>> updateBids = new ArrayList<>();
        updateBids.add(List.of("50000.00", "2.5")); // Update amount
        orderBook.processUpdate(updateBids, new ArrayList<>(), timestamp + 1000);
        orderBook.logOrderBook();

        // Test 3: Process update (remove level with amount 0)
        System.out.println("\nTest 3: Removing ask level (amount = 0)...");
        List<List<String>> updateAsks = new ArrayList<>();
        updateAsks.add(List.of("50001.50", "0")); // Remove this level
        orderBook.processUpdate(new ArrayList<>(), updateAsks, timestamp + 2000);
        orderBook.logOrderBook();

        // Test 4: Add new levels
        System.out.println("\nTest 4: Adding new levels...");
        List<List<String>> newBids = new ArrayList<>();
        newBids.add(List.of("49998.50", "1.7"));

        List<List<String>> newAsks = new ArrayList<>();
        newAsks.add(List.of("50002.50", "0.6"));

        orderBook.processUpdate(newBids, newAsks, timestamp + 3000);
        orderBook.logOrderBook();

        System.out.println("\n=== All tests completed ===");
    }
}

