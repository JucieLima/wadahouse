package br.com.wadahouse.controller;

import br.com.wadahouse.service.AuthenticationService;
import br.com.wadahouse.view.AsyncAction;
import javafx.fxml.FXML;
import javafx.scene.control.*;

public final class LoginController {
    private final AuthenticationService auth;
    private final Runnable onLogin;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private Button submit;
    @FXML private Label message;
    public LoginController(AuthenticationService auth,Runnable onLogin){this.auth=auth;this.onLogin=onLogin;}
    @FXML private void login(){
        String name=username.getText(),secret=password.getText();password.clear();
        AsyncAction.run(submit,message,() -> auth.login(name,secret),user -> {
            if(submit.getScene()!=null && submit.getScene().getWindow()!=null && submit.getScene().getWindow().isShowing())onLogin.run();
            else auth.logout();
        });
    }
}
