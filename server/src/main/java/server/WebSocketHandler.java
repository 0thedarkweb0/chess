package server;

import com.google.gson.Gson;
import dataaccess.BadRequestException;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsContext;
import io.javalin.websocket.WsMessageContext;
import model.GameData;
import service.GameService;
import websocket.commands.UserGameCommand;

import java.util.Map;

public class WebSocketHandler {
    private final Gson gson;
    private final GameService gameService;


    public WebSocketHandler(Gson gson, GameService gameService) {
        this.gson = gson;
        this.gameService = gameService;
    }
    public void handleMessage(WsMessageContext ctx) {
            UserGameCommand command =
                    gson.fromJson(ctx.message(), UserGameCommand.class);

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

    private void handleConnect(WsContext ctx, UserGameCommand command) {

        try {
            GameData game;
            game = gameService.returnGameConnect(
                    command.getAuthToken(),
                    command.getGameID()
            );

            ctx.send(gson.toJson(Map.of(
                    "serverMessageType", "LOAD_GAME",
                    "game", game
            )));
        } catch (DataAccessException e) {
            ctx.send(gson.toJson(Map.of(
                    "serverMessageType", "ERROR",
                    "errorMessage", "Error: could not connect to game"
            )));
        } catch (BadRequestException e) {
            throw new RuntimeException(e);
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

}