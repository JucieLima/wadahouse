package br.com.wadahouse.view;

import br.com.wadahouse.controller.UserManagementController;
import br.com.wadahouse.service.UserManagementService;
import javafx.scene.layout.VBox;
import org.springframework.stereotype.Component;

@Component
public class UserManagementView {
    private final UserManagementService service;
    private final br.com.wadahouse.service.AccessRecoveryService recovery;
    public UserManagementView(UserManagementService service,br.com.wadahouse.service.AccessRecoveryService recovery){this.service=service;this.recovery=recovery;}
    public VBox create(){return FxmlViews.load("/fxml/users.fxml",new UserManagementController(service,recovery));}
}
