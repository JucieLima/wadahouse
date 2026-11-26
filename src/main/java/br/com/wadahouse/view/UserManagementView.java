package br.com.wadahouse.view;

import br.com.wadahouse.controller.UserManagementController;
import br.com.wadahouse.service.UserManagementService;
import javafx.scene.layout.VBox;
import org.springframework.stereotype.Component;

@Component
public class UserManagementView {
    private final UserManagementService service;
    public UserManagementView(UserManagementService service){this.service=service;}
    public VBox create(){return FxmlViews.load("/fxml/users.fxml",new UserManagementController(service));}
}
