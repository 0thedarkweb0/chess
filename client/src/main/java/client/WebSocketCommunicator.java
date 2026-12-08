package client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import websocket.commands.UserGameCommand;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

public class WebSocketCommunicator implements WebSocket.Listener {
    private final String url;
    private final Consumer<JsonObject> observer;
    private final Gson gson = new Gson();
    private final StringBuilder incomingMessage = new StringBuilder();

    private WebSocket socket;

    public WebSocketCommunicator(
            String url,
            Consumer<JsonObject> observer
    ) {
        this.url = url;
        this.observer = observer;
    }

    public void connect() {
        socket = HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .buildAsync(URI.create(url), this)
                .join();
    }

    public void send(UserGameCommand command) {
        if (socket == null) {
            throw new IllegalStateException("WebSocket is not connected.");
        }

        socket.sendText(gson.toJson(command), true).join();
    }

    public void close() {
        if (socket != null) {
            try {
                socket.sendClose(
                        WebSocket.NORMAL_CLOSURE,
                        "Leaving game"
                ).join();
            } catch (RuntimeException ignored) {
                // The server may already have closed the connection.
            }
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        socket = webSocket;
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(
            WebSocket webSocket,
            CharSequence data,
            boolean last
    ) {
        incomingMessage.append(data);

        if (last) {
            JsonObject message = gson.fromJson(
                    incomingMessage.toString(),
                    JsonObject.class
            );
            incomingMessage.setLength(0);
            observer.accept(message);
        }

        webSocket.request(1);
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        System.err.println("WebSocket error: " + error.getMessage());
    }
}