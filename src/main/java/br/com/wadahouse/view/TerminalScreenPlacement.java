package br.com.wadahouse.view;

import java.util.List;
import javafx.geometry.Rectangle2D;

/** Pure monitor selection policy also testable without physical displays. */
public final class TerminalScreenPlacement {
    private TerminalScreenPlacement(){ }
    public static Rectangle2D target(List<Rectangle2D> screens,Rectangle2D primary){return screens.stream().filter(r->!r.equals(primary)).findFirst().orElse(primary);}
}
