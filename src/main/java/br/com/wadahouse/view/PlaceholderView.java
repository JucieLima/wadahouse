package br.com.wadahouse.view;

import br.com.wadahouse.controller.PlaceholderController;
import br.com.wadahouse.service.AuthenticationService;
import javafx.scene.layout.Region;

public final class PlaceholderView {
    private PlaceholderView() { }
    public static Region create(NavigationPage page) {return FxmlViews.load("/fxml/components/placeholder-card.fxml",new PlaceholderController(page));}
}
