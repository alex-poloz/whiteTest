package ua.poloz.model;

import java.math.BigDecimal;

public class PriceLevel {
    private final long timestamp;
    private final String type; // "bid" or "ask"
    private final BigDecimal price;
    private final BigDecimal amount;

    public PriceLevel(long timestamp, String type, BigDecimal price, BigDecimal amount) {
        this.timestamp = timestamp;
        this.type = type;
        this.price = price;
        this.amount = amount;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getType() {
        return type;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    @Override
    public String toString() {
        return String.format("PriceLevel{timestamp=%d, type='%s', price=%s, amount=%s}",
                timestamp, type, price.toPlainString(), amount.toPlainString());
    }
}

