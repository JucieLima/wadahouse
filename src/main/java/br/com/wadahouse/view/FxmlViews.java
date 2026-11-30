package br.com.wadahouse.view;

import java.io.IOException;
import java.util.Objects;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;

/** Loads a fresh scene graph with an explicitly scoped controller for each opening of a view. */
public final class FxmlViews {
    private FxmlViews() { }
    public static <T extends Parent> T load(String resource,Object controller) {
        FXMLLoader loader=new FXMLLoader(Objects.requireNonNull(FxmlViews.class.getResource(resource),resource));
        loader.setControllerFactory(type -> {
            if(!type.isInstance(controller))throw new IllegalStateException("Controller incompatível com "+resource);
            return controller;
        });
        try {T root=loader.load();ThemeManager.install(root);return root;}
        catch(IOException failure){throw new IllegalStateException("Não foi possível carregar a tela "+resource+".",failure);}
    }
}
