package br.com.wadahouse.controller;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.UserManagementService;
import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import static br.com.wadahouse.view.ViewBindings.column;

public final class UserManagementController {
    private final UserManagementService service;
    private final br.com.wadahouse.service.AccessRecoveryService recovery;
    @FXML private VBox root;
    @FXML private TableView<User> table;
    @FXML private TableColumn<User,String> nameColumn,usernameColumn,roleColumn,statusColumn;
    @FXML private TextField username,name,student;
    @FXML private ComboBox<Role> role;
    @FXML private CheckBox active;
    @FXML private PasswordField password;
    @FXML private Label message;
    public UserManagementController(UserManagementService service,br.com.wadahouse.service.AccessRecoveryService recovery){this.service=service;this.recovery=recovery;}
    @FXML private void resetPassword(){
        User affected=table.getSelectionModel().getSelectedItem();
        if(affected==null){UserFeedback.error(root,"Selecione a conta cuja senha deseja redefinir.");return;}
        AccessRecoveryController.show(root.getScene().getWindow(),recovery,AccessRecoveryController.Mode.ADMIN_RESET,recovery.sessionStamp(),affected.id(),affected.name()+" (@"+affected.username()+")");
    }
    @FXML private void initialize(){
        column(nameColumn,User::name);column(usernameColumn,User::username);column(roleColumn,u -> u.role().getDisplayName());column(statusColumn,u -> u.active()?"Ativo":"Inativo");
        role.getItems().setAll(Role.ADMIN,Role.TEACHER,Role.STUDENT);role.setValue(Role.TEACHER);
        table.getSelectionModel().selectedItemProperty().addListener((o,a,user) -> {
            if(user==null)return;
            username.setText(user.username());name.setText(user.name());role.setValue(user.role());active.setSelected(user.active());
            student.setText(user.studentId()==null?"":user.studentId().toString());password.clear();password.setDisable(true);
        });
        refresh();
    }
    @FXML private void fresh(){
        table.getSelectionModel().clearSelection();username.clear();name.clear();student.clear();password.clear();
        password.setDisable(false);role.setValue(Role.TEACHER);active.setSelected(true);
    }
    @FXML private void refresh(){AsyncAction.run(root,message,service::list,rows -> table.getItems().setAll(rows));}
    @FXML private void save(){
        User selected=table.getSelectionModel().getSelectedItem();Long id=selected==null?null:selected.id();Long studentId;
        try{studentId=student.getText().isBlank()?null:Long.valueOf(student.getText().strip());}
        catch(NumberFormatException failure){message.setText("Informe um ID de aluno válido.");UserFeedback.error(root,message.getText());return;}
        String login=username.getText(),fullName=name.getText(),secret=password.getText();Role selectedRole=role.getValue();boolean enabled=active.isSelected();password.clear();
        AsyncAction.run(root,message,() -> service.save(id,login,fullName,selectedRole,enabled,studentId,secret),saved -> {fresh();refresh();});
    }
}
