package client;

import chess.*;
import java.util.Set;

import static ui.EscapeSequences.*;
public class BoardPrint {
    public static void drawBoard(ChessBoard board, boolean blackPerspective,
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
            if (c == colEnd) {
                break;
            }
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

                if (c == colEnd) {
                    break;
                }
            }

            System.out.println(" " + r);
            if (r == rowEnd) {
                break;
            }
        }

        System.out.print("   ");
        for (int c = col; ; c += colStep) {
            System.out.printf(" %c ", (char) ('a' + c - 1));
            if (c == colEnd) {
                break;
            }
        }
        System.out.println();
    }

    private static String pieceText(ChessPiece piece) {
        if (piece == null) {
            return EMPTY;
        }

        String symbol = switch (piece.getPieceType()) {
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
                ? SET_TEXT_COLOR_BLUE
                : SET_TEXT_COLOR_RED;

        return textColor + symbol + RESET_TEXT_COLOR;
    }
}
