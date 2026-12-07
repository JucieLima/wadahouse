package br.com.wadahouse.controller;

import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import java.nio.file.Path;

public final class StartupCheckController {
    @FXML private VBox root;@FXML private Label startupStatus,maintenanceStatus;
    private final Path directory;private final String failure;
    public StartupCheckController(Path directory,String failure){this.directory=directory;this.failure=failure;}
    @FXML private void initialize(){startupStatus.setText(failure);}
    @FXML private void recover(){try{MaintenanceTools.recovery(directory,null);maintenanceStatus.setText("Assistente independente aberto. Esta tela não mantém o ambiente bloqueado. Após corrigir ou recuperar, feche-a e abra novamente o WadaHouse.");}catch(Exception e){UserFeedback.error(root,"Não foi possível abrir o assistente. Use Restore-WadaHouse.ps1 da instalação.");}}
    @FXML private void repair(){
        var confirm=new ButtonType("Solicitar correção administrativa",ButtonBar.ButtonData.YES);
        var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Destino: "+directory+". Feche o WadaHouse e diagnósticos. A manutenção restringe as permissões à conta operacional atual e administradores/SYSTEM, sem transferir a chave de outra conta. Somente esta operação solicitará elevação.",confirm,ButtonType.CANCEL);
        dialog.initOwner(root.getScene().getWindow());dialog.setHeaderText("Corrigir permissões do ambiente?");
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=confirm)return;
        AsyncAction.run(root,maintenanceStatus,()->MaintenanceTools.repairPermissions(directory),maintenanceStatus::setText);
    }
}
