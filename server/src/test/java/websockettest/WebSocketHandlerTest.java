package websockettest;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dataaccess.memory.MemoryAuthDAO;
import dataaccess.memory.MemoryGameDAO;
import io.javalin.Javalin;
import model.AuthData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import server.WebSocketHandler;
import service.GameService;
import websocket.commands.UserGameCommand;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WebSocketHandlerTest {
    private static final String TOKEN = "valid-token";

    private final Gson gson = new Gson();
    private Javalin app;
    private WebSocket socket;
    private MessageListener listener;
    private int gameID;

    @BeforeEach
    void setUp() {
        var authDAO = new MemoryAuthDAO();
        authDAO.createAuth(new AuthData(TOKEN, "alice"));

        var gameDAO = new MemoryGameDAO();
        gameID = gameDAO.createGame("test game");

        var gameService = new GameService(authDAO, gameDAO);
        var handler = new WebSocketHandler(gson, gameService);

        app = Javalin.create();
        app.ws("/ws", ws -> ws.onMessage(handler::handleMessage));
        app.start(0);

        listener = new MessageListener();
        socket = HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .buildAsync(
                        URI.create("ws://localhost:" + app.port() + "/ws"),
                        listener
                )
                .join();
    }

    @AfterEach
    void tearDown() {
        if (socket != null) {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "test complete").join();
        }
        if (app != null) {
            app.stop();
        }
    }

    @Test
    void connectWithValidTokenReturnsLoadGame() throws Exception {
        sendConnect(TOKEN, gameID);

        JsonObject response = gson.fromJson(listener.awaitMessage(), JsonObject.class);

        assertEquals("LOAD_GAME", response.get("serverMessageType").getAsString());
        assertEquals(
                gameID,
                response.getAsJsonObject("game").get("gameID").getAsInt()
        );
    }

    @Test
    void connectWithInvalidTokenReturnsError() throws Exception {
        sendConnect("bad-token", gameID);

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void connectWithUnknownGameReturnsError() throws Exception {
        sendConnect(TOKEN, gameID + 1);

        assertErrorResponse(listener.awaitMessage());
    }

    private void sendConnect(String token, int id) {
        var command = new UserGameCommand(
                UserGameCommand.CommandType.CONNECT,
                token,
                id
        );
        socket.sendText(gson.toJson(command), true).join();
    }

    private void assertErrorResponse(String json) {
        JsonObject response = gson.fromJson(json, JsonObject.class);

        assertEquals("ERROR", response.get("serverMessageType").getAsString());
        assertTrue(
                response.get("errorMessage").getAsString()
                        .toLowerCase()
                        .contains("error")
        );
    }

    private static class MessageListener implements WebSocket.Listener {
        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(
                WebSocket webSocket,
                CharSequence data,
                boolean last
        ) {
            messages.add(data.toString());
            webSocket.request(1);
            return null;
        }

        String awaitMessage() throws InterruptedException {
            String message = messages.poll(2, TimeUnit.SECONDS);
            assertNotNull(message, "Timed out waiting for a WebSocket response");
            return message;
        }
    }
}