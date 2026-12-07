package server;

import chess.*;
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

    private synchronized void handleMakeMove(
            WsContext ctx,
            UserGameCommand command
    ) {
        try {
            if (command.getGameID() == null || command.getMove() == null) {
                sendError(ctx, "Error: missing game ID or move");
                return;
            }

            ConnectedClient connection = clientInfo.get(ctx);
            if (connection == null
                    || connection.gameID() != command.getGameID()) {
                sendError(ctx, "Error: connect to the game before making a move");
                return;
            }

            String username =
                    gameService.usernameForAuthToken(command.getAuthToken());
            if (!username.equals(connection.username())) {
                sendError(ctx, "Error: invalid auth token for this connection");
                return;
            }

            if (connection.color() == null) {
                sendError(ctx, "Error: observers cannot make moves");
                return;
            }

            GameData gameData = gameService.returnGameConnect(
                    command.getAuthToken(),
                    command.getGameID()
            );
            ChessGame game = gameData.game();
            ChessMove move = command.getMove();

            if (game.isGameOver() || game.isInCheckmate(game.getTeamTurn())
                    || game.isInStalemate(game.getTeamTurn())) {
                sendError(ctx, "Error: the game is over");
                return;
            }

            if (notValidPosition(move.getStartPosition())
                    || notValidPosition(move.getEndPosition())) {
                sendError(ctx, "Error: invalid move position");
                return;
            }

            ChessPiece piece =
                    game.getBoard().getPiece(move.getStartPosition());
            ChessGame.TeamColor playerColor =
                    ChessGame.TeamColor.valueOf(
                            connection.color().toUpperCase()
                    );

            if (piece == null || piece.getTeamColor() != playerColor) {
                sendError(ctx, "Error: you can only move your own pieces");
                return;
            }

            game.makeMove(move);

            GameData updatedGame = new GameData(
                    gameData.gameID(),
                    gameData.whiteUsername(),
                    gameData.blackUsername(),
                    gameData.gameName(),
                    game
            );
            gameService.updateGame(updatedGame);

            broadcastLoadGame(gameData.gameID(), updatedGame);
            broadcastNotification(
                    gameData.gameID(),
                    username + " made move " + move + ".",
                    ctx
            );

            String resultNotification = getResultNotification(updatedGame);
            if (resultNotification != null) {
                broadcastNotification(
                        gameData.gameID(),
                        resultNotification,
                        null
                );
            }
        } catch (InvalidMoveException | BadRequestException | UnauthorizedException e) {
            sendError(ctx, "Error: " + e.getMessage());
        } catch (DataAccessException e) {
            sendError(ctx, "Error: could not make move");
        }
    }

    private synchronized void handleLeave(
            WsContext ctx,
            UserGameCommand command
    ) {
        try {
            if (command.getGameID() == null) {
                sendError(ctx, "Error: missing game ID");
                return;
            }

            ConnectedClient connection = clientInfo.get(ctx);
            if (connection == null
                    || connection.gameID() != command.getGameID()) {
                sendError(ctx, "Error: connect to the game before leaving");
                return;
            }

            String username =
                    gameService.usernameForAuthToken(command.getAuthToken());
            if (!username.equals(connection.username())) {
                sendError(ctx, "Error: invalid auth token for this connection");
                return;
            }

            GameData gameData = gameService.returnGameConnect(
                    command.getAuthToken(),
                    command.getGameID()
            );

            String whiteUsername = gameData.whiteUsername();
            String blackUsername = gameData.blackUsername();

            if ("white".equals(connection.color())) {
                if (!username.equals(whiteUsername)) {
                    sendError(ctx, "Error: you are not the white player");
                    return;
                }
                whiteUsername = null;
            } else if ("black".equals(connection.color())) {
                if (!username.equals(blackUsername)) {
                    sendError(ctx, "Error: you are not the black player");
                    return;
                }
                blackUsername = null;
            }

            if (connection.color() != null) {
                gameService.updateGame(new GameData(
                        gameData.gameID(),
                        whiteUsername,
                        blackUsername,
                        gameData.gameName(),
                        gameData.game()
                ));
            }

            broadcastNotification(
                    gameData.gameID(),
                    username + " left the game.",
                    ctx
            );
            removeConnection(ctx);
        } catch (BadRequestException | UnauthorizedException e) {
            sendError(ctx, "Error: " + e.getMessage());
        } catch (DataAccessException e) {
            sendError(ctx, "Error: could not leave game");
        }
    }

    private synchronized void handleResign(
            WsContext ctx,
            UserGameCommand command
    ) {
        try {
            if (command.getGameID() == null) {
                sendError(ctx, "Error: missing game ID");
                return;
            }

            ConnectedClient connection = clientInfo.get(ctx);
            if (connection == null
                    || connection.gameID() != command.getGameID()) {
                sendError(ctx, "Error: connect to the game before resigning");
                return;
            }

            String username =
                    gameService.usernameForAuthToken(command.getAuthToken());
            if (!username.equals(connection.username())) {
                sendError(ctx, "Error: invalid auth token for this connection");
                return;
            }

            if (connection.color() == null) {
                sendError(ctx, "Error: observers cannot resign");
                return;
            }

            GameData gameData = gameService.returnGameConnect(
                    command.getAuthToken(),
                    command.getGameID()
            );
            ChessGame game = gameData.game();
            ChessGame.TeamColor teamToMove = game.getTeamTurn();

            if (game.isGameOver()
                    || game.isInCheckmate(teamToMove)
                    || game.isInStalemate(teamToMove)) {
                sendError(ctx, "Error: the game is over");
                return;
            }

            game.setGameOver(true);

            GameData resignedGame = new GameData(
                    gameData.gameID(),
                    gameData.whiteUsername(),
                    gameData.blackUsername(),
                    gameData.gameName(),
                    game
            );
            gameService.updateGame(resignedGame);

            broadcastNotification(
                    gameData.gameID(),
                    username + " resigned the game.",
                    null
            );
        } catch (BadRequestException | UnauthorizedException e) {
            sendError(ctx, "Error: " + e.getMessage());
        } catch (DataAccessException e) {
            sendError(ctx, "Error: could not resign from game");
        }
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

    private boolean notValidPosition(ChessPosition position) {
        return position == null
                || position.getRow() < 1
                || position.getRow() > 8
                || position.getColumn() < 1
                || position.getColumn() > 8;
    }

    private void broadcastLoadGame(int gameID, GameData game) {
        Set<WsContext> gameClients = clientsByGame.get(gameID);
        if (gameClients == null) {
            return;
        }

        for (WsContext client : new ArrayList<>(gameClients)) {
            try {
                client.send(gson.toJson(Map.of(
                        "serverMessageType", "LOAD_GAME",
                        "game", game
                )));
            } catch (RuntimeException e) {
                removeConnection(client);
            }
        }
    }

    private void broadcastNotification(
            int gameID,
            String message,
            WsContext excludedClient
    ) {
        Set<WsContext> gameClients = clientsByGame.get(gameID);
        if (gameClients == null) {
            return;
        }

        for (WsContext client : new ArrayList<>(gameClients)) {
            if ((excludedClient != null) && client.equals(excludedClient)){
                continue;
            }

            try {
                sendNotification(client, message);
            } catch (RuntimeException e) {
                removeConnection(client);
            }
        }
    }

    private String getResultNotification(GameData gameData) {
        ChessGame game = gameData.game();
        ChessGame.TeamColor teamToMove = game.getTeamTurn();
        String username = teamToMove == ChessGame.TeamColor.WHITE
                ? gameData.whiteUsername()
                : gameData.blackUsername();

        if (game.isInCheckmate(teamToMove)) {
            return username + " is in checkmate.";
        }
        if (game.isInStalemate(teamToMove)) {
            return username + " is in stalemate.";
        }
        if (game.isInCheck(teamToMove)) {
            return username + " is in check.";
        }

        return null;
    }

}