package br.com.wadahouse.controller;

import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

public final class InitialSetupController {
    private final InitialSetupService setup;
    private final AccessRecoveryService recovery;
    private final Runnable complete;
    private int step;
    private boolean busy,committed;
    private AccessRecoveryService.Code generated;
    @FXML private VBox root,academyPage,adminPage,codePage;
    @FXML private Label heading,message,academyValue,locationValue,adminValue,themeValue,stepOne,stepTwo,stepThree;
    @FXML private Label academyError,cityError,stateError,themeError,nameError,usernameError,emailError,passwordError,confirmationError;
    @FXML private TextField academy,city,name,username,email;
    @FXML private ComboBox<String> state;
    @FXML private ComboBox<VisualTheme> theme;
    @FXML private PasswordInput password,confirmation;
    @FXML private RecoveryCodePane code;
    @FXML private PasswordRequirements requirements;
    private String issuedAccount;
    @FXML private Button previous,next,finish;
    public InitialSetupController(InitialSetupService setup,AccessRecoveryService recovery,Runnable complete){this.setup=setup;this.recovery=recovery;this.complete=complete;}
    @FXML private void openRecovery(){
        if(busy)return;
        try{MaintenanceTools.recovery(setup.dataRoot(),null);message.setText("Assistente aberto. Feche esta configuração antes de efetivar a restauração; não é necessário criar uma conta ou concluir o cadastro inicial.");}
        catch(Exception e){UserFeedback.error(root,"Não foi possível abrir o assistente de recuperação. Use Restore-WadaHouse.ps1 da instalação.");}
    }
    @FXML private void initialize(){
        for(var label:java.util.List.of(academyError,cityError,stateError,themeError,nameError,usernameError,emailError,passwordError,confirmationError)){
            label.visibleProperty().bind(label.textProperty().isNotEmpty());label.managedProperty().bind(label.visibleProperty());
        }
        message.visibleProperty().bind(message.textProperty().isNotEmpty());message.managedProperty().bind(message.visibleProperty());
        code.setZone(recovery.academyZone());requirements.observe(password,username::getText);username.textProperty().addListener((o,a,b)->requirements.update(password.getText(),b));finish.disableProperty().bind(code.confirmedProperty().not());
        for(var field:java.util.List.of(academy,city,name,username,email)){field.textProperty().addListener((o,a,b)->clearErrors());}
        for(var field:java.util.List.of(academy,city,name,username,email)){if(field.getParent() instanceof VBox box&&box.getChildren().getFirst() instanceof Label label){label.setLabelFor(field);field.setAccessibleText(label.getText());}}
        state.valueProperty().addListener((o,a,b)->clearErrors());theme.valueProperty().addListener((o,a,b)->clearErrors());
        theme.getItems().setAll(VisualTheme.values());theme.setValue(VisualTheme.KIMURA_WADA);
        theme.valueProperty().addListener((o,a,b)->{if(b!=null){ThemeManager.current().apply(b);themeValue.setText(b.toString());}});
        state.getItems().setAll("","AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS","MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO");state.setValue("");render();
        for(var page:java.util.List.of(academyPage,adminPage))for(int i=1;i<page.getChildren().size();i++){
            var editor=page.getChildren().get(i);var before=page.getChildren().get(i-1);
            if(!(editor instanceof Label)&&before instanceof Label label){label.setLabelFor(editor);editor.setAccessibleText(label.getText());}
        }
    }
    private static void show(Node n,boolean visible){n.setVisible(visible);n.setManaged(visible);}
    private void render(){
        heading.setText(switch(step){case 0->"1 de 3 — Sua academia";case 1->"2 de 3 — Conta administrativa";default->"3 de 3 — Recuperação e revisão";});
        show(academyPage,step==0);show(adminPage,step==1);show(codePage,step==2);show(previous,step>0);show(next,step<2);show(finish,step==2);
        heading.setVisible(step!=2);heading.setManaged(step!=2);
        var steps=java.util.List.of(stepOne,stepTwo,stepThree);for(int i=0;i<3;i++){var label=steps.get(i);label.setText(i<step?"✓":Integer.toString(i+1));label.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("active"),i<=step);}
        (step==0?academy:step==1?name:code).requestFocus();
    }
    private InitialSetupService.Request request(){return new InitialSetupService.Request(academy.getText(),city.getText(),state.getValue(),username.getText(),name.getText(),email.getText(),password.getText(),confirmation.getText(),theme.getValue()==null?"":theme.getValue().name());}
    @FXML private void previous(){if(code.isDisabled()){message.setText("Aguarde a exportação do código antes de voltar.");return;}step--;message.setText("");render();}
    @FXML private void next(){
        clearErrors();
        if(step==0){if(academy.getText().isBlank()){((Label)root.lookup("#academyError")).setText("Informe o nome da academia para continuar.");academy.requestFocus();return;}step=1;render();return;}
        var request=request();busy=true;
        code.setAccount("@"+username.getText().strip().toLowerCase(java.util.Locale.ROOT));
        String account=username.getText().strip().toLowerCase(java.util.Locale.ROOT);
        boolean changed=generated!=null&&(!account.equals(issuedAccount)||!generated.available());
        if(changed){clearCode();message.setText("Um novo código será gerado para esta conta. As cópias anteriores não serão válidas.");}
        var retained=generated;
        AsyncAction.run(root,message,()->{setup.validate(request);return retained==null?recovery.prepareCode():retained;},issued->{busy=false;generated=issued;issuedAccount=account;if(retained==null)code.display(issued.text());
            code.setAccount("@"+account);code.setAcademy(academy.getText());academyValue.setText(academy.getText());locationValue.setText(city.getText()+" / "+state.getValue());adminValue.setText(name.getText()+" (@"+account+")");themeValue.setText(String.valueOf(theme.getValue()));step=2;render();if(changed)message.setText("Código substituído. Guarde a nova cópia; as anteriores não serão válidas.");
        },failure->{busy=false;validation(failure);});
    }
    private void clearErrors(){for(var n:root.lookupAll(".setup-field-error"))((Label)n).setText("");}
    private void validation(Throwable failure){
        if(failure instanceof InitialSetupService.Validation invalid){
            step=java.util.Set.of("academy","city","state","theme").contains(invalid.field())?0:1;render();
            ((Label)root.lookup("#"+invalid.field()+"Error")).setText(invalid.getMessage());
            var editor=root.lookup("#setup-"+invalid.field());if(editor!=null)editor.requestFocus();
        }else message.setText(UserFeedback.description(failure));
    }
    @FXML private void finish(){
        if(code.isDisabled()){message.setText("Aguarde a exportação do código antes de concluir.");return;}
        var request=request();var issued=generated;boolean stored=code.confirmed();busy=true;
        AsyncAction.run(root,message,()->{setup.finish(request,issued,stored);return true;},ok->{busy=false;committed=true;password.clear();confirmation.clear();clearCode();
            var alert=new br.com.wadahouse.view.AppDialog(AppDialog.Kind.SUCCESS,"Academia e conta administrativa salvas. Entre com o usuário e a senha que você criou.",ButtonType.OK);alert.initOwner(root.getScene().getWindow());alert.setHeaderText("Configuração concluída");alert.showAndWait();complete.run();
        },failure->{busy=false;UserFeedback.error(root,UserFeedback.description(failure));
            // A committed DB with an interrupted marker/theme write must finish recovery, not create another admin.
            AsyncAction.query(root,message,setup::state,state->{if(state==InitialSetupService.State.READY){committed=true;password.clear();confirmation.clear();clearCode();complete.run();}},error->message.setText(UserFeedback.description(error)));
        });
    }
    public boolean requestClose(){
        if(busy||code.isDisabled()){message.setText("Aguarde a conclusão da operação antes de fechar.");return false;}
        if(!committed){var alert=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"A configuração ainda não foi concluída. Os campos desta sessão serão descartados; você poderá iniciar o assistente novamente ao abrir o aplicativo.",ButtonType.YES,ButtonType.CANCEL);alert.initOwner(root.getScene().getWindow());alert.setHeaderText("Sair da configuração inicial?");if(alert.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.YES)return false;}
        password.clear();confirmation.clear();clearCode();return true;
    }
    private void clearCode(){code.clear();if(generated!=null)generated.clear();generated=null;}
}
