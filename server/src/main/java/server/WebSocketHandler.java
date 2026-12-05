package server;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dataaccess.BadRequestException;
import dataaccess.DataAccessException;
import dataaccess.UnauthorizedException;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsContext;
import io.javalin.websocket.WsMessageContext;
import model.GameData;
import service.GameService;
import websocket.commands.UserGameCommand;

import java.util.*;

public class WebSocketHandler {
    private final Gson gson;
    private final GameService gameService;
    private final Map<Integer, Set<WsContext>> clientsByGame = new HashMap<>();
    private final Map<WsContext, ConnectedClient> clientInfo = new HashMap<>();

    private record ConnectedClient(int gameID, String username, String color) {}


    public WebSocketHandler(Gson gson, GameService gameService) {
        this.gson = gson;
        this.gameService = gameService;
    }
    public void handleMessage(WsMessageContext ctx) {
            UserGameCommand command;
            try {
            command = gson.fromJson(ctx.message(), UserGameCommand.class);
            } catch (JsonParseException e) {
            sendError(ctx, "Error: invalid WebSocket command");
            return;
            }

            if (command == null || command.getCommandType() == null) {
                System.err.println("Invalid WebSocket command");
                return;
            }

            switch (command.getCommandType()) {
                case CONNECT -> handleConnect(ctx, command);
                case MAKE_MOVE -> handleMakeMove(ctx, command);
                case LEAVE -> handleLeave(ctx, command);
                case RESIGN -> handleResign(ctx, command);
            }
    }

    private synchronized void handleConnect(WsContext ctx, UserGameCommand command) {

        try {
            GameData game;
            game = gameService.returnGameConnect(
                    command.getAuthToken(),
                    command.getGameID()
            );
            String username =
                    gameService.usernameForAuthToken(command.getAuthToken());

            String color = null;
            if (username.equals(game.whiteUsername())) {
                color = "white";
            } else if (username.equals(game.blackUsername())) {
                color = "black";
            }

            removeConnection(ctx);

            Set<WsContext> gameClients = clientsByGame.computeIfAbsent(
                    game.gameID(),
                    ignored -> new HashSet<>()
            );
            List<WsContext> existingClients = new ArrayList<>(gameClients);

            gameClients.add(ctx);
            clientInfo.put(ctx, new ConnectedClient(
                    game.gameID(),
                    username,
                    color
            ));
            try {
                ctx.send(gson.toJson(Map.of(
                        "serverMessageType", "LOAD_GAME",
                        "game", game
                )));
            }catch (RuntimeException e){
                removeConnection(ctx);
                return;
            }
            String notification = color == null
                    ? username + " connected as an observer."
                    : username + " connected as " + color + ".";

            for (WsContext existingClient : existingClients) {
                try {
                    sendNotification(existingClient, notification);
                } catch (RuntimeException e) {
                    removeConnection(existingClient);
                }
            }

        } catch (BadRequestException | UnauthorizedException e) {
            sendError(ctx, "Error: " + e.getMessage());
        } catch (DataAccessException e) {
            sendError(ctx, "Error: could not connect to game");
        }
    }

    private void handleMakeMove(WsContext ctx, UserGameCommand command) {
        // TODO: implement later
    }

    private void handleLeave(WsContext ctx, UserGameCommand command) {
        // TODO: implement later
    }

    private void handleResign(WsContext ctx, UserGameCommand command) {
        // TODO: implement later
    }

    private void sendError(WsContext ctx, String message) {
        ctx.send(gson.toJson(Map.of(
                "serverMessageType", "ERROR",
                "errorMessage", message
        )));
    }

    public synchronized void handleClose(WsCloseContext ctx) {
        removeConnection(ctx);
    }

    private void removeConnection(WsContext ctx) {
        ConnectedClient connection = clientInfo.remove(ctx);
        if (connection == null) {
            return;
        }

        Set<WsContext> gameClients = clientsByGame.get(connection.gameID());
        if (gameClients != null) {
            gameClients.remove(ctx);
            if (gameClients.isEmpty()) {
                clientsByGame.remove(connection.gameID());
            }
        }
    }

    private void sendNotification(WsContext ctx, String message) {
        ctx.send(gson.toJson(Map.of(
                "serverMessageType", "NOTIFICATION",
                "message", message
        )));
    }

}