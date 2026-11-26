package br.com.wadahouse.controller;

import br.com.wadahouse.view.NavigationPage;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

public final class PlaceholderController {
    private final NavigationPage page;
    @FXML private Label heading,description;
    public PlaceholderController(NavigationPage page){this.page=page;}
    @FXML private void initialize(){heading.setText(page.heading());description.setText(page.description());}
}
