package ua.poloz.orderbook;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.poloz.model.PriceLevel;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentSkipListMap;

public class OrderBook {
    private static final Logger logger = LoggerFactory.getLogger(OrderBook.class);

    private final String market;
    private final int maxDepth;

    // TreeMap для автоматичної сортування: bids - від вищої до нижчої, asks - від нижчої до вищої
    private final ConcurrentSkipListMap<BigDecimal, PriceLevel> bids;
    private final ConcurrentSkipListMap<BigDecimal, PriceLevel> asks;

    private long lastUpdateTimestamp;

    public OrderBook(String market, int maxDepth) {
        this.market = market;
        this.maxDepth = maxDepth;
        // Bids: descending order (highest price first)
        this.bids = new ConcurrentSkipListMap<>(Comparator.reverseOrder());
        // Asks: ascending order (lowest price first)
        this.asks = new ConcurrentSkipListMap<>();
        this.lastUpdateTimestamp = System.currentTimeMillis();
    }

    public synchronized void processSnapshot(List<List<String>> bidsData, List<List<String>> asksData, long timestamp) {
        logger.debug("Processing snapshot for {}", market);

        bids.clear();
        asks.clear();

        // Process bids [price, amount]
        for (List<String> bid : bidsData) {
            BigDecimal price = new BigDecimal(bid.get(0));
            BigDecimal amount = new BigDecimal(bid.get(1));
            bids.put(price, new PriceLevel(timestamp, "bid", price, amount));
        }

        // Process asks [price, amount]
        for (List<String> ask : asksData) {
            BigDecimal price = new BigDecimal(ask.get(0));
            BigDecimal amount = new BigDecimal(ask.get(1));
            asks.put(price, new PriceLevel(timestamp, "ask", price, amount));
        }

        this.lastUpdateTimestamp = timestamp;
        logger.info("Snapshot loaded: {} bids, {} asks", bids.size(), asks.size());
    }

    public synchronized void processUpdate(List<List<String>> bidsData, List<List<String>> asksData, long timestamp) {
        // Process bid updates
        for (List<String> bid : bidsData) {
            BigDecimal price = new BigDecimal(bid.get(0));
            BigDecimal amount = new BigDecimal(bid.get(1));

            if (amount.compareTo(BigDecimal.ZERO) == 0) {
                // Remove price level
                bids.remove(price);
            } else {
                // Update or add price level
                bids.put(price, new PriceLevel(timestamp, "bid", price, amount));
            }
        }

        // Process ask updates
        for (List<String> ask : asksData) {
            BigDecimal price = new BigDecimal(ask.get(0));
            BigDecimal amount = new BigDecimal(ask.get(1));

            if (amount.compareTo(BigDecimal.ZERO) == 0) {
                // Remove price level
                asks.remove(price);
            } else {
                // Update or add price level
                asks.put(price, new PriceLevel(timestamp, "ask", price, amount));
            }
        }

        this.lastUpdateTimestamp = timestamp;
    }

    public synchronized void logOrderBook() {
        logger.info("========================================");
        logger.info("ORDER BOOK for {} at {}", market, new Date(lastUpdateTimestamp));
        logger.info("========================================");

        // Get top N asks (reversed for better display - highest ask at top)
        List<PriceLevel> topAsks = asks.values().stream()
                .limit(maxDepth)
                .toList();

        logger.info("--- ASKS (selling) ---");
        // Display asks in reverse order (highest price first)
        for (int i = topAsks.size() - 1; i >= 0; i--) {
            PriceLevel ask = topAsks.get(i);
            logger.info("ASK  | Price: {} | Amount: {} | Timestamp: {}",
                    ask.getPrice().toPlainString(),
                    ask.getAmount().toPlainString(),
                    ask.getTimestamp());
        }

        logger.info("--- SPREAD ---");

        // Get top N bids
        List<PriceLevel> topBids = bids.values().stream()
                .limit(maxDepth)
                .toList();

        logger.info("--- BIDS (buying) ---");
        for (PriceLevel bid : topBids) {
            logger.info("BID  | Price: {} | Amount: {} | Timestamp: {}",
                    bid.getPrice().toPlainString(),
                    bid.getAmount().toPlainString(),
                    bid.getTimestamp());
        }

        logger.info("========================================");
        logger.info("Total: {} bids, {} asks", bids.size(), asks.size());
        logger.info("========================================\n");
    }

    public String getMarket() {
        return market;
    }

    public long getLastUpdateTimestamp() {
        return lastUpdateTimestamp;
    }
}

