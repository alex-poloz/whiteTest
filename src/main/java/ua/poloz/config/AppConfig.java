package ua.poloz.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class AppConfig {
    private final Properties properties;

    public AppConfig(String configFile) {
        properties = new Properties();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(configFile)) {
            if (input == null) {
                throw new RuntimeException("Unable to find " + configFile);
            }
            properties.load(input);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load configuration", e);
        }
    }

    public String getWebSocketUrl() {
        return properties.getProperty("websocket.url");
    }

    public String getMarket() {
        return properties.getProperty("market");
    }

    public int getLogIntervalSeconds() {
        return Integer.parseInt(properties.getProperty("log.interval.seconds", "10"));
    }

    public int getOrderBookDepth() {
        return Integer.parseInt(properties.getProperty("orderbook.depth", "50"));
    }

    public int getPingIntervalSeconds() {
        return Integer.parseInt(properties.getProperty("ping.interval.seconds", "50"));
    }
}

