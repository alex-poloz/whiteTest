package ua.poloz.websocket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.poloz.orderbook.OrderBook;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class WhiteBitWebSocketClient extends WebSocketClient {
    private static final Logger logger = LoggerFactory.getLogger(WhiteBitWebSocketClient.class);

    private final Gson gson;
    private final OrderBook orderBook;
    private final String market;
    private final int pingIntervalSeconds;
    private final ScheduledExecutorService scheduler;
    private final AtomicInteger requestIdCounter;

    public WhiteBitWebSocketClient(URI serverUri, String market, OrderBook orderBook, int pingIntervalSeconds) {
        super(serverUri);
        this.gson = new Gson();
        this.market = market;
        this.orderBook = orderBook;
        this.pingIntervalSeconds = pingIntervalSeconds;
        this.scheduler = Executors.newScheduledThreadPool(1);
        this.requestIdCounter = new AtomicInteger(1);
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        logger.info("WebSocket connection opened to WhiteBIT");

        // Subscribe to depth updates
        subscribeToDepth();

        // Start ping scheduler to keep connection alive
        startPingScheduler();
    }

    @Override
    public void onMessage(String message) {
        logger.debug("Received message: {}", message);

        try {
            JsonObject jsonMessage = gson.fromJson(message, JsonObject.class);

            // Check if it's a notification (depth update) - doesn't have 'id' field
            if (jsonMessage.has("method")) {
                String method = jsonMessage.get("method").getAsString();

                if ("depth_update".equals(method)) {
                    handleDepthUpdate(jsonMessage);
                }
            }
            // Check if it's a response to our request - has 'id' field
            else if (jsonMessage.has("id")) {
                handleResponse(jsonMessage);
            }

        } catch (Exception e) {
            logger.error("Error processing message: {}", message, e);
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        logger.warn("WebSocket connection closed. Code: {}, Reason: {}, Remote: {}", code, reason, remote);
        scheduler.shutdownNow();
    }

    @Override
    public void onError(Exception ex) {
        logger.error("WebSocket error occurred", ex);
    }

    /**
     * Subscribes to market depth updates.
     * Sends a JSON-RPC request to the server.
     */
    private void subscribeToDepth() {
        // Subscribe to depth updates according to WhiteBIT API
        // JSON RPC format: {"id": 1, "method": "depth_subscribe", "params": [MARKET, LIMIT, INTERVAL, true]}
        JsonObject subscribeMessage = new JsonObject();
        subscribeMessage.addProperty("id", requestIdCounter.getAndIncrement());
        subscribeMessage.addProperty("method", "depth_subscribe");

        JsonArray params = new JsonArray();
        params.add(market);
        params.add(100); // limit: number of price levels
        params.add("0"); // interval: "0" for real-time updates
        params.add(true); // true to receive snapshot first

        subscribeMessage.add("params", params);

        String message = gson.toJson(subscribeMessage);
        logger.info("Subscribing to depth updates: {}", message);
        send(message);
    }

    /**
     * Handles JSON-RPC responses from the server.
     * Checks for errors and logs success status.
     *
     * @param response The JSON response object
     */
    private void handleResponse(JsonObject response) {
        int requestId = response.get("id").getAsInt();

        // Check for errors
        if (response.has("error") && !response.get("error").isJsonNull()) {
            JsonObject error = response.get("error").getAsJsonObject();
            int errorCode = error.get("code").getAsInt();
            String errorMessage = error.get("message").getAsString();

            logger.error("WebSocket API error for request {}: Code={}, Message={}",
                    requestId, errorCode, errorMessage);

            // Handle specific error codes
            switch (errorCode) {
                case 1 -> logger.error("Invalid argument in request");
                case 2 -> logger.error("Internal server error");
                case 3 -> logger.error("Service unavailable");
                case 4 -> logger.error("Method not found");
                case 5 -> logger.error("Service timeout");
                default -> logger.error("Unknown error code: {}", errorCode);
            }
            return;
        }

        // Process successful result
        if (response.has("result") && !response.get("result").isJsonNull()) {
            JsonElement result = response.get("result");

            // Check if it's a pong response
            if (result.isJsonPrimitive() && "pong".equals(result.getAsString())) {
                logger.debug("Received pong response for request {}", requestId);
                return;
            }

            // Check if it's a subscription confirmation
            if (result.isJsonObject()) {
                JsonObject resultObj = result.getAsJsonObject();

                if (resultObj.has("status")) {
                    String status = resultObj.get("status").getAsString();
                    if ("success".equals(status)) {
                        logger.info("Subscription successful for request {}", requestId);
                    }
                }
            }
        }
    }

    /**
     * Handles depth update notifications.
     * Parses the update data and delegates to OrderBook.
     *
     * @param message The JSON notification message
     */
    private void handleDepthUpdate(JsonObject message) {
        JsonArray params = message.get("params").getAsJsonArray();

        if (params.size() >= 2) {
            // params[0] - data object with timestamp, update_id, asks, bids
            // params[1] - market name (e.g., "BTC_USDT")
            JsonObject data = params.get(0).getAsJsonObject();
            String market = params.get(1).getAsString();

            // Extract data from update
            long timestampMs = (long)(data.get("timestamp").getAsDouble() * 1000); // convert to milliseconds
            long updateId = data.get("update_id").getAsLong();

            // Check if this is first message (snapshot) or incremental update
            boolean isSnapshot = !data.has("past_update_id");

            if (!isSnapshot) {
                long pastUpdateId = data.get("past_update_id").getAsLong();
                logger.debug("Processing incremental update {} (prev: {}) for {}", updateId, pastUpdateId, market);
            } else {
                logger.info("Processing initial snapshot (update_id: {}) for {}", updateId, market);
            }

            // Parse asks and bids
            List<List<String>> asks = parseOrderBookSide(data.get("asks").getAsJsonArray());
            List<List<String>> bids = parseOrderBookSide(data.get("bids").getAsJsonArray());

            // Process update
            if (isSnapshot) {
                orderBook.processSnapshot(bids, asks, timestampMs);
            } else {
                orderBook.processUpdate(bids, asks, timestampMs);
            }
        }
    }

    private List<List<String>> parseOrderBookSide(JsonArray sideArray) {
        List<List<String>> result = new ArrayList<>();

        for (JsonElement element : sideArray) {
            JsonArray priceLevel = element.getAsJsonArray();
            List<String> level = new ArrayList<>();
            level.add(priceLevel.get(0).getAsString()); // price
            level.add(priceLevel.get(1).getAsString()); // amount
            result.add(level);
        }

        return result;
    }

    private void startPingScheduler() {
        // Send ping every N seconds to keep connection alive
        scheduler.scheduleAtFixedRate(() -> {
            try {
                if (isOpen()) {
                    JsonObject pingMessage = new JsonObject();
                    pingMessage.addProperty("id", requestIdCounter.getAndIncrement());
                    pingMessage.addProperty("method", "ping");
                    pingMessage.add("params", new JsonArray());

                    String message = gson.toJson(pingMessage);
                    logger.debug("Sending ping: {}", message);
                    send(message);
                }
            } catch (Exception e) {
                logger.error("Error sending ping", e);
            }
        }, pingIntervalSeconds, pingIntervalSeconds, TimeUnit.SECONDS);
    }

    public void shutdown() {
        scheduler.shutdownNow();
        close();
    }
}
