package server;

import com.google.gson.Gson;
import io.javalin.websocket.WsContext;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;

public class WebSocketHandler {
    private final Gson gson;

    public WebSocketHandler(Gson gson) {
        this.gson = gson;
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
        // TODO: implement later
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