package client;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static ui.EscapeSequences.*;

import chess.*;
import com.google.gson.Gson;
import model.AuthData;
import model.GameData;
import websocket.commands.UserGameCommand;

public class ClientMain {
    public static void main(String[] args) {
        System.out.println("Welcome to Chris's 240 chess. Type help to get started");
        Scanner scanner = new Scanner(System.in);
        ServerFacade facade = new ServerFacade(8080);
        AuthData currentUser = null;
        boolean running = true;
        List<ServerFacade.GameInfo> games = List.of();
        while (running) {
            System.out.print("> ");
            String command = scanner.nextLine().trim().toLowerCase();
            if(currentUser==null) {
                switch (command) {
                    case "help":
                        System.out.println("Available commands: login, register, help, quit");
                        break;
                    case "quit":
                        running = false;
                        break;

                    case "login":
                        System.out.print("Username: ");
                        String username = scanner.nextLine();

                        System.out.print("Password: ");
                        String password = scanner.nextLine();

                        try {
                            currentUser = facade.login(username, password);
                            System.out.println("Login successful. Welcome, " + currentUser.username() + ".");
                        } catch (IllegalStateException e) {
                            System.out.println(e.getMessage());
                        } catch (IOException e) {
                            System.out.println("Could not connect to the server.");
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            System.out.println("Login was interrupted.");
                        }break;
                    case "register":
                        System.out.print("Username: ");
                        String newUsername = scanner.nextLine();
                        System.out.print("Password: ");
                        String newPassword = scanner.nextLine();
                        System.out.print("Email: ");
                        String email = scanner.nextLine();
                        try{
                            currentUser = facade.register(newUsername, newPassword, email);
                            System.out.println("Registration successful. Welcome, " + currentUser.username() + ".");
                        } catch (IllegalStateException e) {
                            System.out.println(e.getMessage());
                        } catch (IOException e) {
                            System.out.println("Could not connect to the server.");
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            System.out.println("Registration was interrupted.");
                        }break;
                    default:
                        System.out.println("Unknown command. Type help to see available commands.");}
            }else{
                System.out.println("Commands: help, logout, create game, list games, play game, observe, quit.");
                switch (command) {
                    case "help":
                        System.out.println("Commands: help, logout, create game, list games, play game, observe, quit");
                        break;
                    case "logout":
                        try {
                            facade.logout(currentUser.authToken());
                            currentUser = null;
                            System.out.println("Logged out.");
                        } catch (IllegalStateException e) {
                            System.out.println(e.getMessage());
                        } catch (IOException e) {
                            System.out.println("Could not connect to the server.");
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            System.out.println("Logout was interrupted.");
                        }
                        break;
                    case "create game":
                        createGameHelp(games,scanner,currentUser,facade);
                        break;
                    case "list games":
                        listGameHelp(games, currentUser,facade);
                        break;
                    case "play game": {
                        playGameHelp(games,scanner,currentUser,facade);
                        break;}
                    case "observe": {
                        observeHelp(games,scanner,facade,currentUser);
                        break;}
                    case "quit":
                        running = false;
                        break;
                    default:
                        System.out.println("Unknown command. Type help to see available commands.");
                }}}
        scanner.close();}
    private static void drawBoard(ChessBoard board, boolean blackPerspective,
                                  Set<ChessPosition> highlighted
    ) {
        int row = blackPerspective ? 1 : 8;
        int rowEnd = blackPerspective ? 8 : 1;
        int rowStep = blackPerspective ? 1 : -1;
        int col = blackPerspective ? 8 : 1;
        int colEnd = blackPerspective ? 1 : 8;
        int colStep = blackPerspective ? -1 : 1;
        System.out.print("\n ");
        for (int c = col; ; c += colStep) {
            System.out.printf(" %c ", (char) ('a' + c - 1));
            if (c == colEnd) {break;}
        }
        System.out.println();

        for (int r = row; ; r += rowStep) {
            System.out.print(r + " ");

            for (int c = col; ; c += colStep) {
                ChessPosition position = new ChessPosition(r, c);
                String background = highlighted.contains(position)
                        ? SET_BG_COLOR_YELLOW
                        : ((r + c) % 2 == 1
                        ? SET_BG_COLOR_LIGHT_GREY
                        : SET_BG_COLOR_DARK_GREEN);

                ChessPiece piece = board.getPiece(position);
                System.out.print(background + pieceText(piece) + RESET_BG_COLOR);

                if (c == colEnd){break;}
            }

            System.out.println(" " + r);
            if (r == rowEnd) {break;}
        }

        System.out.print("   ");
        for (int c = col; ; c += colStep) {
            System.out.printf(" %c ", (char) ('a' + c - 1));
            if (c == colEnd) {break;}
        }
        System.out.println();
    }
    private static String pieceText(ChessPiece piece) {
        if (piece == null) {
            return EMPTY;
        }

        String symbol = switch(piece.getPieceType()){
            case KING -> piece.getTeamColor() == ChessGame.TeamColor.WHITE
                    ? WHITE_KING : BLACK_KING;
            case QUEEN -> piece.getTeamColor() == ChessGame.TeamColor.WHITE
                    ? WHITE_QUEEN : BLACK_QUEEN;
            case ROOK -> piece.getTeamColor() == ChessGame.TeamColor.WHITE
                    ? WHITE_ROOK : BLACK_ROOK;
            case BISHOP -> piece.getTeamColor() == ChessGame.TeamColor.WHITE
                    ? WHITE_BISHOP : BLACK_BISHOP;
            case KNIGHT -> piece.getTeamColor() == ChessGame.TeamColor.WHITE
                    ? WHITE_KNIGHT : BLACK_KNIGHT;
            case PAWN -> piece.getTeamColor() == ChessGame.TeamColor.WHITE
                    ? WHITE_PAWN : BLACK_PAWN;
        };

        String textColor = piece.getTeamColor() == ChessGame.TeamColor.WHITE
                ?  SET_TEXT_COLOR_BLUE
                : SET_TEXT_COLOR_RED;

        return textColor + symbol + RESET_TEXT_COLOR;
    }
    private static void observeHelp(List<ServerFacade.GameInfo> games, Scanner scanner,ServerFacade facade, AuthData currentUser) {
        try {
            games = facade.listGame(currentUser.authToken());
        }catch (IllegalStateException e){
            System.out.println(e.getMessage());
        } catch (IOException e){
            System.out.println("Could not connect to the server");
        } catch (InterruptedException e){
            Thread.currentThread().interrupt();
            System.out.println("List games was interrupted");
        }
        if (games.isEmpty()) {
            System.out.println("List games first so you can choose a game.");
            return;
        }

        System.out.print("Game number: ");
        int number;
        try {
            number = Integer.parseInt(scanner.nextLine().trim());
        } catch (NumberFormatException e) {
            System.out.println("Enter a number from the game list.");
            return;
        }
        if (number < 1 || number > games.size()) {
            System.out.println("That game number is not in the list.");
            return;
        }
        ServerFacade.GameInfo selectedGame = games.get(number - 1);
        System.out.println("Observing " + selectedGame.gameName() + ".");
        startGameplay(
                scanner,
                facade,
                currentUser,
                selectedGame,
                null
        );    }
    private static void playGameHelp(List<ServerFacade.GameInfo> games, Scanner scanner, AuthData currentUser, ServerFacade facade){
        try {
            games = facade.listGame(currentUser.authToken());
        }catch (IllegalStateException e){
            System.out.println(e.getMessage());
        } catch (IOException e){
            System.out.println("Could not connect to the server");
        } catch (InterruptedException e){
            Thread.currentThread().interrupt();
            System.out.println("List games was interrupted");
        }

        System.out.print("Game number: ");
        int number;
        try {
            number = Integer.parseInt(scanner.nextLine().trim());
        } catch (NumberFormatException e) {
            System.out.println("Enter a number from the game list.");
            return;
        }

        if (number < 1 || number > games.size()) {
            System.out.println("That game number is not in the list.");
            return;
        }

        System.out.print("Color (WHITE or BLACK): ");
        String color = scanner.nextLine().trim().toUpperCase();
        if (!color.equals("WHITE") && !color.equals("BLACK")) {
            System.out.println("Choose WHITE or BLACK.");
            return;
        }
        ServerFacade.GameInfo selectedGame = games.get(number - 1);
        try {
            facade.joinGame(
                    currentUser.authToken(),
                    selectedGame.gameID(),
                    color
            );
            System.out.println("Joined " + selectedGame.gameName() + " as " + color + ".");
            startGameplay(
                    scanner,
                    facade,
                    currentUser,
                    selectedGame,
                    color
            );
        }catch (IllegalStateException e){
            System.out.println(e.getMessage());
        }catch (IOException e){
            System.out.println("Could not connect to the server.");
        }catch (InterruptedException e){
            Thread.currentThread().interrupt();
            System.out.println("Joining the game was interrupted.");
        }
    }
    private static void startGameplay(
            Scanner scanner,
            ServerFacade facade,
            AuthData currentUser,
            ServerFacade.GameInfo selectedGame,
            String color
    ) {
        boolean blackPerspective = "BLACK".equals(color);
        AtomicReference<GameData> currentGame = new AtomicReference<>();
        AtomicReference<Set<ChessPosition>> highlighted =
                new AtomicReference<>(Set.of());

        WebSocketCommunicator websocket = createGameplayWebSocket(
                facade, currentGame, highlighted, blackPerspective
        );

        try {
            websocket.connect();
            websocket.send(new UserGameCommand(
                    UserGameCommand.CommandType.CONNECT,
                    currentUser.authToken(),
                    selectedGame.gameID()
            ));

            System.out.println(
                    "Gameplay commands: help, redraw, move <from> <to> "
                            + "[q|r|b|n], highlight <square>, resign, leave"
            );

            runGameplayCommands(
                    scanner, websocket, currentUser, selectedGame, color,
                    blackPerspective, currentGame, highlighted
            );
        } catch (RuntimeException e) {
            System.out.println(
                    "Could not continue the game connection: " + e.getMessage()
            );
        } finally {
            websocket.close();
        }

    }
    private static void listGameHelp(List<ServerFacade.GameInfo> games, AuthData currentUser, ServerFacade facade){
        System.out.print("Games: ");
        try{
            games = facade.listGame(currentUser.authToken());
            if(games.isEmpty()){
                System.out.println("There are no games.");
            }else{
                for (int i = 0; i < games.size(); i++) {
                    ServerFacade.GameInfo game = games.get(i);
                    String white = game.whiteUsername() == null
                            ? "open" : game.whiteUsername();
                    String black = game.blackUsername() == null
                            ? "open" : game.blackUsername();
                    System.out.printf(
                            "%d. %s (White: %s, Black: %s)%n",
                            i + 1, game.gameName(), white, black
                    );
                }
            }
        } catch (IllegalStateException e){
            System.out.println(e.getMessage());
        } catch (IOException e){
            System.out.println("Could not connect to the server");
        } catch (InterruptedException e){
            Thread.currentThread().interrupt();
            System.out.println("List games was interrupted");
        }
    }
    private static void createGameHelp(List<ServerFacade.GameInfo> games, Scanner scanner,AuthData currentUser, ServerFacade facade){
        System.out.print("Game Name: ");
        String gameName = scanner.nextLine();
        try{
            facade.createGame(currentUser.authToken(), gameName);
        } catch (IllegalStateException e) {
            System.out.println(e.getMessage());
        } catch (IOException e) {
            System.out.println("Could not connect to the server.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Create games was interrupted.");
        }
    }
    private static ChessPosition parsePosition(String square) {
        if (square.length() != 2) {
            throw new IllegalArgumentException(
                    "Enter a square such as e2."
            );
        }

        char file = Character.toLowerCase(square.charAt(0));
        char rank = square.charAt(1);
        if (file < 'a' || file > 'h' || rank < '1' || rank > '8') {
            throw new IllegalArgumentException(
                    "Enter a square from a1 through h8."
            );
        }

        return new ChessPosition(rank - '0', file - 'a' + 1);
    }
    private static ChessPiece.PieceType parsePromotion(String piece) {
        return switch (piece.toLowerCase()) {
            case "q" -> ChessPiece.PieceType.QUEEN;
            case "r" -> ChessPiece.PieceType.ROOK;
            case "b" -> ChessPiece.PieceType.BISHOP;
            case "n" -> ChessPiece.PieceType.KNIGHT;
            default -> throw new IllegalArgumentException(
                    "Promotion must be q, r, b, or n."
            );
        };
    }
    private static void runGameplayCommands(
            Scanner scanner,
            WebSocketCommunicator websocket,
            AuthData currentUser,
            ServerFacade.GameInfo selectedGame,
            String color,
            boolean blackPerspective,
            AtomicReference<GameData> currentGame,
            AtomicReference<Set<ChessPosition>> highlighted
    ) {
        while (true) {
            System.out.print("game> ");
            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            String[] words = input.split("\\s+");
            String command = words[0].toLowerCase();

            switch (command) {
                case "help" ->
                        System.out.println(
                                "Commands: help, redraw, "
                                        + "move <from> <to> [q|r|b|n], "
                                        + "highlight <square>, resign, leave"
                        );

                case "redraw" -> {
                    GameData game = currentGame.get();
                    if (game == null) {
                        System.out.println("The game board is loading.");
                    } else {
                        drawBoard(
                                game.game().getBoard(),
                                blackPerspective,
                                highlighted.get()
                        );
                    }
                }

                case "move" -> {
                    if (words.length < 3 || words.length > 4) {
                        System.out.println(
                                "Use: move <from> <to> [q|r|b|n]"
                        );
                        continue;
                    }

                    try {
                        ChessMove move = new ChessMove(
                                parsePosition(words[1]),
                                parsePosition(words[2]),
                                words.length == 4
                                        ? parsePromotion(words[3])
                                        : null
                        );
                        websocket.send(new UserGameCommand(
                                UserGameCommand.CommandType.MAKE_MOVE,
                                currentUser.authToken(),
                                selectedGame.gameID(),
                                move
                        ));
                    } catch (IllegalArgumentException e) {
                        System.out.println(e.getMessage());
                    }
                }

                case "highlight" -> {
                    if (words.length != 2) {
                        System.out.println("Use: highlight <square>");
                        continue;
                    }

                    GameData game = currentGame.get();
                    if (game == null) {
                        System.out.println("The game board is loading.");
                        continue;
                    }

                    try {
                        ChessPosition position = parsePosition(words[1]);
                        Collection<ChessMove> moves =
                                game.game().validMoves(position);
                        if (moves == null) {
                            System.out.println(
                                    "There is no piece on that square."
                            );
                            continue;
                        }

                        Set<ChessPosition> squares = new HashSet<>();
                        squares.add(position);
                        for (ChessMove move : moves) {
                            squares.add(move.getEndPosition());
                        }

                        highlighted.set(squares);
                        drawBoard(
                                game.game().getBoard(),
                                blackPerspective,
                                squares
                        );
                    } catch (IllegalArgumentException e) {
                        System.out.println(e.getMessage());
                    }
                }

                case "resign" -> {
                    if (color == null) {
                        System.out.println(
                                "Observers cannot resign."
                        );
                        continue;
                    }

                    System.out.print("Resign from the game? (yes/no): ");
                    String answer = scanner.nextLine().trim();
                    if (answer.equalsIgnoreCase("yes")
                            || answer.equalsIgnoreCase("y")) {
                        websocket.send(new UserGameCommand(
                                UserGameCommand.CommandType.RESIGN,
                                currentUser.authToken(),
                                selectedGame.gameID()
                        ));
                    }
                }

                case "leave" -> {
                    websocket.send(new UserGameCommand(
                            UserGameCommand.CommandType.LEAVE,
                            currentUser.authToken(),
                            selectedGame.gameID()
                    ));
                    return;
                }

                default ->
                        System.out.println(
                                "Unknown gameplay command. Type help."
                        );
            }
        }
    }
    private static WebSocketCommunicator createGameplayWebSocket(
            ServerFacade facade,
            AtomicReference<GameData> currentGame,
            AtomicReference<Set<ChessPosition>> highlighted,
            boolean blackPerspective
    ) {
        Gson gson = new Gson();

        return facade.createWebSocket(message -> {
            String type = message.get("serverMessageType").getAsString();

            synchronized (System.out) {
                switch (type) {
                    case "LOAD_GAME" -> {
                        GameData game = gson.fromJson(
                                message.get("game"),
                                GameData.class
                        );
                        currentGame.set(game);
                        highlighted.set(Set.of());
                        drawBoard(
                                game.game().getBoard(),
                                blackPerspective,
                                highlighted.get()
                        );
                    }
                    case "NOTIFICATION" ->
                            System.out.println(
                                    message.get("message").getAsString()
                            );
                    case "ERROR" ->
                            System.out.println(
                                    message.get("errorMessage").getAsString()
                            );
                    default -> System.out.println("Unknown server message.");
                }
            }
        });
    }
}

