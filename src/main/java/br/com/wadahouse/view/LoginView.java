package br.com.wadahouse.view;

import br.com.wadahouse.controller.LoginController;
import br.com.wadahouse.service.AuthenticationService;
import javafx.scene.layout.VBox;

public final class LoginView {
    private LoginView() { }
    public static VBox create(AuthenticationService auth,Runnable onLogin) {return FxmlViews.load("/fxml/login.fxml",new LoginController(auth,onLogin));}
}
