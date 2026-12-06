package br.com.wadahouse.controller;

import br.com.wadahouse.service.AccessRecoveryService;
import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;

/** One dialog for public recovery, own recovery code and authorized administrative resets. */
public final class AccessRecoveryController {
    public enum Mode { RECOVER, OWN_CODE, ADMIN_RESET }
    private final AccessRecoveryService service;
    private final Mode mode;
    private final long stamp,target;
    private final String targetName;
    private Stage stage;
    private AccessRecoveryService.Permit permit;
    private boolean busy,committed;
    private AccessRecoveryService.Code generated;
    @FXML private VBox root,credentials,passwords;
    @FXML private Label title,help,message;
    @FXML private TextField username,recovery;
    @FXML private PasswordInput current,replacement,confirmation;
    @FXML private PasswordRequirements requirements;
    @FXML private Label passwordLabel;
    @FXML private RecoveryCodePane issued;
    @FXML private Button next,finish,cancel;
    public AccessRecoveryController(AccessRecoveryService service,Mode mode,long stamp,long target,String targetName){this.service=service;this.mode=mode;this.stamp=stamp;this.target=target;this.targetName=targetName;}
    public static Stage show(Window owner,AccessRecoveryService service,Mode mode,long stamp,long target,String name){
        var controller=new AccessRecoveryController(service,mode,stamp,target,name);
        var page=FxmlViews.<javafx.scene.Parent>load("/fxml/access-recovery.fxml",controller);
        var window=new Stage();controller.stage=window;window.initOwner(owner);window.initModality(Modality.WINDOW_MODAL);
        window.setTitle("WadaHouse | Segurança de acesso");window.setScene(new javafx.scene.Scene(page,660,650));window.setMinWidth(600);window.setMinHeight(550);ThemeManager.current().watch(window.getScene());
        window.setOnCloseRequest(e->{if(!controller.leave())e.consume();});window.setOnHidden(e->controller.clear());window.show();WindowPlacement.center(window,owner);return window;
    }
    @FXML private void initialize(){
        if(mode!=Mode.ADMIN_RESET)finish.disableProperty().bind(issued.confirmedProperty().not());
        requirements.observe(replacement,()->mode==Mode.RECOVER?username.getText():targetName);
        passwordLabel.setText(mode==Mode.ADMIN_RESET?"Senha temporária":"Nova senha");
        title.setText(switch(mode){case RECOVER->"Recuperar acesso";case OWN_CODE->"Recuperação de acesso — "+targetName;case ADMIN_RESET->"Redefinir senha de "+targetName;});
        issued.setAccount(targetName);issued.setZone(service.academyZone());
        AsyncAction.query(root,message,service::academyName,issued::setAcademy,failure->message.setText("Não foi possível carregar a identificação da academia. Reabra esta janela antes de exportar o código."));
        help.setText(mode==Mode.RECOVER?"Informe seu usuário e código. Sem o código, procure outro administrador ou o suporte técnico.":mode==Mode.OWN_CODE?"Confirme sua senha atual. O código anterior permanece válido até a confirmação do novo.":"Conta afetada: "+targetName+". Confirme sua senha e defina uma frase-senha temporária. O titular deverá alterá-la no próximo acesso.");
        show(credentials,mode==Mode.RECOVER);show(current,mode!=Mode.RECOVER);show(passwords,mode==Mode.ADMIN_RESET);show(issued,false);show(finish,mode==Mode.ADMIN_RESET);show(next,mode!=Mode.ADMIN_RESET);
    }
    private static void show(javafx.scene.Node n,boolean value){n.setVisible(value);n.setManaged(value);}
    @FXML private void next(){
        String login=username.getText(),code=recovery.getText(),secret=current.getText();busy=true;
        AsyncAction.run(root,message,()->{
            if(mode==Mode.RECOVER)return service.validate(login,code);
            return service.prepareForAccount(stamp,secret);
        },result->{busy=false;
            if(mode==Mode.RECOVER){permit=(AccessRecoveryService.Permit)result;title.setText("Recuperar acesso — @"+login.strip().toLowerCase(java.util.Locale.ROOT));issued.setAccount("@"+login.strip().toLowerCase(java.util.Locale.ROOT));show(credentials,false);show(passwords,true);
                help.setText("Defina sua nova senha e guarde o novo código antes de confirmar. O código anterior será invalidado somente após o salvamento.");recovery.clear();prepareCode();
            }else{current.setVisible(false);current.setManaged(false);help.setText("Guarde o novo código e confirme abaixo. A substituição será efetivada ao salvar.");generated=(AccessRecoveryService.Code)result;issued.display(generated.text());show(issued,true);show(next,false);show(finish,true);}
        },failure->{busy=false;message.setText(UserFeedback.description(failure));});
    }
    private void prepareCode(){busy=true;AsyncAction.run(root,message,service::prepareCode,code->{busy=false;generated=code;issued.display(code.text());show(issued,true);show(next,false);show(finish,true);},failure->{busy=false;if(permit!=null)permit.cancel();show(credentials,true);show(passwords,false);message.setText(UserFeedback.description(failure));});}
    @FXML private void finish(){
        if(issued.isDisabled()){message.setText("Aguarde a exportação do código antes de confirmar.");return;}
        String secret=current.getText(),password=replacement.getText(),confirm=confirmation.getText();var code=generated;boolean stored=issued.confirmed();busy=true;
        AsyncAction.run(root,message,()->{
            switch(mode){case RECOVER->service.recover(permit,password,confirm,code,stored);case OWN_CODE->service.replace(stamp,secret,code,stored);case ADMIN_RESET->service.resetByAdministrator(stamp,target,secret,password,confirm);}
            return true;
        },ok->{busy=false;committed=true;clear();root.setDisable(false);show(finish,false);show(next,false);show(help,false);cancel.setText(mode==Mode.RECOVER?"Retornar ao login":"Concluir");message.getStyleClass().remove("form-message");message.getStyleClass().add("requirement-met");title.setText("✓ Operação concluída");title.getStyleClass().add("security-success");show(issued,false);show(passwords,false);show(current,false);
            message.setText(mode==Mode.RECOVER?"Senha redefinida e código anterior invalidado. Feche esta janela e entre com a nova senha.":mode==Mode.OWN_CODE?"Novo código salvo. O código anterior foi invalidado.":"Senha temporária salva. Entregue-a ao titular por um meio seguro; a troca será exigida no próximo acesso.");
        },failure->{busy=false;message.setText(UserFeedback.description(failure));});
    }
    @FXML private void cancel(){if(leave())stage.close();}
    private boolean leave(){
        if(busy||issued.isDisabled()){message.setText("Aguarde a confirmação da operação antes de fechar.");return false;}
        if(!committed&&(generated!=null||!replacement.getText().isBlank()||!current.getText().isBlank()||!recovery.getText().isBlank())){
            var alert=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"Sair cancela esta operação e descarta os campos preenchidos. Nenhuma alteração ainda foi salva.",ButtonType.YES,ButtonType.CANCEL);alert.initOwner(stage);alert.setHeaderText("Cancelar operação de segurança?");
            if(alert.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.YES)return false;
        }clear();return true;
    }
    private void clear(){if(permit!=null)permit.cancel();issued.clear();if(generated!=null)generated.clear();generated=null;current.clear();replacement.clear();confirmation.clear();recovery.clear();}
}
