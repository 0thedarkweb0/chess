package websockettest;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dataaccess.memory.MemoryAuthDAO;
import dataaccess.memory.MemoryGameDAO;
import io.javalin.Javalin;
import model.AuthData;
import model.GameData;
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
    private static final String BLACK_TOKEN = "black-token";
    private static final String OBSERVER_TOKEN = "observer-token";
    private static final String TOKEN = "valid-token";

    private final Gson gson = new Gson();
    private Javalin app;
    private WebSocket socket;
    private MessageListener listener;
    private int gameID;
    private MemoryGameDAO gameDAO;

    @BeforeEach
    void setUp() throws Exception {
        var authDAO = new MemoryAuthDAO();
        authDAO.createAuth(new AuthData(TOKEN, "alice"));
        authDAO.createAuth(new AuthData(BLACK_TOKEN, "bob"));
        authDAO.createAuth(new AuthData(OBSERVER_TOKEN, "observer"));

        gameDAO = new MemoryGameDAO();
        gameID = gameDAO.createGame("test game");

        gameDAO.updateGame(new GameData(
                gameID,
                "alice",
                "bob",
                "test game",
                new ChessGame()
        ));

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
    @Test
    void validMoveSavesGameAndReturnsUpdatedGame() throws Exception {
        connect(TOKEN);

        ChessPosition start = new ChessPosition(2, 5);
        ChessPosition end = new ChessPosition(4, 5);
        sendMove(TOKEN, new ChessMove(start, end, null));

        JsonObject response =
                gson.fromJson(listener.awaitMessage(), JsonObject.class);

        assertEquals(
                "LOAD_GAME",
                response.get("serverMessageType").getAsString()
        );
        assertNull(gameDAO.getGame(gameID).game().getBoard().getPiece(start));
        assertNotNull(gameDAO.getGame(gameID).game().getBoard().getPiece(end));
        assertEquals(
                ChessGame.TeamColor.BLACK,
                gameDAO.getGame(gameID).game().getTeamTurn()
        );
    }

    @Test
    void blackCannotMoveBeforeWhite() throws Exception {
        connect(BLACK_TOKEN);

        ChessMove move = new ChessMove(
                new ChessPosition(7, 5),
                new ChessPosition(5, 5),
                null
        );
        sendMove(BLACK_TOKEN, move);

        assertErrorResponse(listener.awaitMessage());
        assertEquals(
                ChessGame.TeamColor.WHITE,
                gameDAO.getGame(gameID).game().getTeamTurn()
        );
    }

    @Test
    void observerCannotMakeMove() throws Exception {
        connect(OBSERVER_TOKEN);

        ChessMove move = new ChessMove(
                new ChessPosition(2, 5),
                new ChessPosition(4, 5),
                null
        );
        sendMove(OBSERVER_TOKEN, move);

        assertErrorResponse(listener.awaitMessage());
        assertEquals(
                ChessGame.TeamColor.WHITE,
                gameDAO.getGame(gameID).game().getTeamTurn()
        );
    }

    @Test
    void moveNoConnect() throws Exception {
        sendMove(TOKEN, new ChessMove(
                new ChessPosition(2, 5),
                new ChessPosition(4, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveBadToken() throws Exception {
        connect(TOKEN);
        sendMove("bad-token", new ChessMove(
                new ChessPosition(2, 5),
                new ChessPosition(4, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveWrongGame() throws Exception {
        connect(TOKEN);
        sendMove(TOKEN, gameID + 1, new ChessMove(
                new ChessPosition(2, 5),
                new ChessPosition(4, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveMissingData() throws Exception {
        connect(TOKEN);

        sendCommand(new UserGameCommand(
                UserGameCommand.CommandType.MAKE_MOVE,
                TOKEN,
                gameID
        ));
        assertErrorResponse(listener.awaitMessage());

        sendCommand(new UserGameCommand(
                UserGameCommand.CommandType.MAKE_MOVE,
                TOKEN,
                null,
                new ChessMove(
                        new ChessPosition(2, 5),
                        new ChessPosition(4, 5),
                        null
                )
        ));
        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveBadPosition() throws Exception {
        connect(TOKEN);
        sendMove(TOKEN, new ChessMove(
                new ChessPosition(0, 5),
                new ChessPosition(2, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveOwnPiece() throws Exception {
        connect(BLACK_TOKEN);
        sendMove(BLACK_TOKEN, new ChessMove(
                new ChessPosition(2, 5),
                new ChessPosition(4, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveIllegal() throws Exception {
        connect(TOKEN);
        sendMove(TOKEN, new ChessMove(
                new ChessPosition(1, 1),
                new ChessPosition(1, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
        assertEquals(
                ChessGame.TeamColor.WHITE,
                gameDAO.getGame(gameID).game().getTeamTurn()
        );
    }

    @Test
    void resignWorks() throws Exception {
        connect(TOKEN);
        sendResign(TOKEN);

        JsonObject response =
                gson.fromJson(listener.awaitMessage(), JsonObject.class);
        assertEquals(
                "NOTIFICATION",
                response.get("serverMessageType").getAsString()
        );
        assertTrue(
                response.get("message").getAsString().contains("alice")
        );
        assertTrue(
                gameDAO.getGame(gameID).game().isGameOver()
        );
    }

    @Test
    void resignNoConnect() throws Exception {
        sendResign(TOKEN);

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void resignBadToken() throws Exception {
        connect(TOKEN);
        sendResign(BLACK_TOKEN);

        assertErrorResponse(listener.awaitMessage());
        assertFalse(gameDAO.getGame(gameID).game().isGameOver());
    }

    @Test
    void resignMissingId() throws Exception {
        connect(TOKEN);
        sendCommand(new UserGameCommand(
                UserGameCommand.CommandType.RESIGN,
                TOKEN,
                null
        ));

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void resignObserver() throws Exception {
        connect(OBSERVER_TOKEN);
        sendResign(OBSERVER_TOKEN);

        assertErrorResponse(listener.awaitMessage());
        assertFalse(gameDAO.getGame(gameID).game().isGameOver());
    }

    @Test
    void resignTwice() throws Exception {
        connect(TOKEN);
        sendResign(TOKEN);
        listener.awaitMessage();

        sendResign(TOKEN);

        assertErrorResponse(listener.awaitMessage());
    }

    @Test
    void moveAfterResign() throws Exception {
        connect(TOKEN);
        sendResign(TOKEN);
        listener.awaitMessage();

        sendMove(TOKEN, new ChessMove(
                new ChessPosition(2, 5),
                new ChessPosition(4, 5),
                null
        ));

        assertErrorResponse(listener.awaitMessage());
        assertTrue(gameDAO.getGame(gameID).game().isGameOver());
        assertEquals(
                ChessGame.TeamColor.WHITE,
                gameDAO.getGame(gameID).game().getTeamTurn()
        );
    }

    private void sendConnect(String token, int id) {
        var command = new UserGameCommand(
                UserGameCommand.CommandType.CONNECT,
                token,
                id
        );
        socket.sendText(gson.toJson(command), true).join();
    }

    private void connect(String token) throws Exception {
        sendConnect(token, gameID);

        JsonObject response =
                gson.fromJson(listener.awaitMessage(), JsonObject.class);
        assertEquals(
                "LOAD_GAME",
                response.get("serverMessageType").getAsString()
        );
    }

    private void sendMove(String token, ChessMove move) {
        sendMove(token, gameID, move);
    }

    private void sendMove(String token, int id, ChessMove move) {
        sendCommand(new UserGameCommand(
                UserGameCommand.CommandType.MAKE_MOVE,
                token,
                id,
                move
        ));
    }

    private void sendResign(String token) {
        sendCommand(new UserGameCommand(
                UserGameCommand.CommandType.RESIGN,
                token,
                gameID
        ));
    }

    private void sendCommand(UserGameCommand command) {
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