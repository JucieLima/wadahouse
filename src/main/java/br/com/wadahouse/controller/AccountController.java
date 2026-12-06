package br.com.wadahouse.controller;

import br.com.wadahouse.model.AccountData;
import br.com.wadahouse.model.User;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import br.com.wadahouse.repository.AccountProfileRepository.Photo;
import javafx.scene.layout.*;
import javafx.util.StringConverter;

public final class AccountController {
    private final AuthenticationService auth;
    private final AccountProfileService profiles;
    private final Consumer<User> onUpdated;
    private final long stamp;
    private AccountProfileService.Snapshot snapshot;
    private AccountData baseline;
    private long photoRevision;
    @FXML private ImageView photo;
    @FXML private Label profileLocation;
    @FXML private Button avatarButton,changePhoto;
    private boolean filling,busy,disposed,promptOpen;
    private Map<String,String> errors=Map.of();
    private final Map<String,Node> editors=new LinkedHashMap<>();
    @FXML private VBox root,errorSummary;
    @FXML private HBox loading,successBanner;
    @FXML private Label name,initials,identity,role,graduation,operation,successText,summaryText,status,updatedAt,legacyAddress,legacyEmergency,instruction,message,passwordHint;
    @FXML private TextField fullName,email,street,number,complement,neighborhood,city,weight,emergencyName;
    @FXML private MaskedTextField postalCode;
    @FXML private PhoneInput phone,emergencyPhone;
    @FXML private DatePicker birthDate;
    @FXML private ComboBox<String> state;
    @FXML private GridPane basicGrid,addressGrid,emergencyGrid;
    @FXML private TabPane tabs;
    @FXML private Tab personalTab,securityTab;
    @FXML private PasswordInput existing,replacement,confirm;
    @FXML private Label recoveryStatus;
    @FXML private Button recoveryButton;
    @FXML private Button saveProfile,cancelProfile,save,clearPassword,retry,focusError;
    private final DateTimeFormatter dateFormat=DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);

    public AccountController(AuthenticationService auth,AccountProfileService profiles,Consumer<User> onUpdated){this.auth=auth;this.profiles=profiles;this.onUpdated=onUpdated;stamp=profiles.sessionStamp();}
    @FXML private void initialize(){
        editors.put("name",fullName);editors.put("email",email);editors.put("phone",phone);editors.put("birthDate",birthDate);
        editors.put("postalCode",postalCode);editors.put("street",street);editors.put("number",number);editors.put("complement",complement);
        editors.put("neighborhood",neighborhood);editors.put("city",city);editors.put("state",state);editors.put("weight",weight);
        editors.put("emergencyName",emergencyName);editors.put("emergencyPhone",emergencyPhone);
        state.getItems().setAll("","AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS","MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO");
        birthDate.setConverter(new StringConverter<>() {
            public String toString(LocalDate d){return d==null?"":dateFormat.format(d);}
            public LocalDate fromString(String text){
                try{return text==null||text.isBlank()?null:LocalDate.parse(text,dateFormat);}
                catch(DateTimeException ex){
                    LocalDate previous=birthDate.getValue();
                    javafx.application.Platform.runLater(()->{
                        if(Objects.equals(previous,birthDate.getValue())&&birthDate.getEditor().getText().equals(toString(previous)))birthDate.getEditor().setText(text);
                    });
                    return previous;
                }
            }
        });
        for(var editor:editors.values()){
            if(editor instanceof TextInputControl field)field.textProperty().addListener((o,a,b)->changed());
            else if(editor instanceof PhoneInput field)field.textProperty().addListener((o,a,b)->changed());
        }
        for(var editor:editors.values()){
            var label=(Label)((VBox)editor.getParent()).getChildren().getFirst();
            label.setLabelFor(editor);editor.setAccessibleText(label.getText().replace("*","obrigatório"));
        }
        birthDate.getEditor().textProperty().addListener((o,a,b)->changed());birthDate.valueProperty().addListener((o,a,b)->changed());
        state.valueProperty().addListener((o,a,b)->changed());
        for(var field:List.of(existing,replacement,confirm))field.textProperty().addListener((o,a,b)->passwordChanged());
        root.widthProperty().addListener((o,a,b)->reflow(b.doubleValue()));
        reload();
    }
    private boolean validScreen(){
        if(disposed)return false;
        if(profiles.isCurrent(stamp))return true;
        busy=false;visible(loading,false);clearSecrets();tabs.setDisable(true);avatarButton.setDisable(true);changePhoto.setDisable(true);
        summaryText.setText("Sua sessão mudou ou foi encerrada. Saia da conta e entre novamente para continuar.");
        visible(focusError,false);visible(errorSummary,true);return false;
    }
    private void visible(Node node,boolean show){node.setVisible(show);node.setManaged(show);}
    private void busy(boolean value,String text){busy=value;operation.setText(text);visible(loading,value);tabs.setDisable(value);refreshButtons();}
    @FXML private void reload(){load(null);}
    private void load(String result){
        if(busy||disposed)return;
        busy(true,"Carregando seus dados…");visible(retry,false);
        AsyncAction.run(tabs,operation,()->profiles.load(stamp),loaded->{
            if(!validScreen())return;fill(loaded);busy(false,"");if(result!=null)success(result);
        },failure->{if(!validScreen())return;busy(false,"");tabs.setDisable(snapshot==null);visible(retry,true);showFailure(failure);});
    }
    private void fill(AccountProfileService.Snapshot loaded){
        filling=true;snapshot=loaded;var d=loaded.data();
        fullName.setText(d.name());email.setText(d.email());phone.setText(d.phone());postalCode.setText(d.postalCode());
        street.setText(d.street());number.setText(d.number());complement.setText(d.complement());neighborhood.setText(d.neighborhood());city.setText(d.city());state.setValue(d.state());
        weight.setText(d.weight());emergencyName.setText(d.emergencyName());emergencyPhone.setText(d.emergencyPhone());
        try{birthDate.setValue(d.birthDate().isBlank()?null:LocalDate.parse(d.birthDate()));}catch(DateTimeException ex){birthDate.setValue(null);birthDate.getEditor().setText(d.birthDate());}
        legacyAddress.setText("Endereço anterior: "+loaded.user().profile().address()+"\nEste texto será mantido até que você preencha um novo endereço nos campos abaixo.");
        visible(legacyAddress,d.street().isBlank()&&!loaded.user().profile().address().isBlank());
        legacyEmergency.setText("Contato anterior: "+loaded.user().profile().emergencyContact()+"\nEste texto será mantido até que você preencha um novo contato abaixo.");
        visible(legacyEmergency,d.emergencyName().isBlank()&&d.emergencyPhone().isBlank()&&!loaded.user().profile().emergencyContact().isBlank());
        updateIdentity(loaded.user());showPhoto(loaded.photo());
        profileLocation.setText(d.city()+(d.state().isBlank()?"":" • "+d.state()));visible(profileLocation,!d.city().isBlank());
        graduation.setText("Graduação acadêmica: "+loaded.graduation());
        updatedAt.setText(loaded.updatedAt()==null?"Ainda não há uma data registrada de atualização deste perfil.":"Última atualização dos dados pessoais: "+DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(loaded.updatedAt())));
        boolean mandatory=loaded.user().passwordChangeRequired();personalTab.setDisable(mandatory);
        instruction.setText(mandatory?"Troca obrigatória: defina sua senha pessoal para liberar os módulos.":"Confirme a senha atual para definir uma nova senha.");
        if(mandatory)tabs.getSelectionModel().select(securityTab);
        baseline=read();filling=false;changed();reflow(root.getWidth());refreshRecovery();
    }
    private void refreshRecovery(){
        AsyncAction.query(recoveryButton,recoveryStatus,()->auth.recovery().hasCode(stamp),active->{if(disposed)return;recoveryStatus.setText(active?"Há um código ativo. O código original não pode ser consultado.":"Você ainda não possui um código ativo.");recoveryButton.setText(active?"Gerar novo código":"Gerar código de recuperação");},failure->{if(!disposed)recoveryStatus.setText(UserFeedback.description(failure));});
    }
    @FXML private void manageRecovery(){
        if(!validScreen())return;
        var dialog=AccessRecoveryController.show(root.getScene().getWindow(),auth.recovery(),AccessRecoveryController.Mode.OWN_CODE,stamp,0,snapshot.user().name()+" (@"+snapshot.user().username()+")");
        dialog.addEventHandler(javafx.stage.WindowEvent.WINDOW_HIDDEN,event->{if(!disposed)refreshRecovery();});
    }
    private void updateIdentity(User user){
        name.setText(user.name());var words=user.name().strip().split("\\s+");
        initials.setText(((words[0].isEmpty()?"?":words[0].substring(0,1))+(words.length>1?words[words.length-1].substring(0,1):"")).toUpperCase(Locale.ROOT));
        identity.setText("@"+user.username()+" • ID: "+user.id());role.setText(user.role().toString());
    }
    private AccountData read(){
        String birth=birthDate.getEditor().getText();
        try{birth=birth==null||birth.isBlank()?"":LocalDate.parse(birth,dateFormat).toString();}catch(DateTimeException ignored){/* O validador exibirá o erro sem descartar a entrada. */}
        return new AccountData(fullName.getText(),email.getText(),phone.getText(),birth,postalCode.getText(),street.getText(),number.getText(),complement.getText(),neighborhood.getText(),city.getText(),state.getValue()==null?"":state.getValue(),weight.getText(),emergencyName.getText(),emergencyPhone.getText());
    }
    private boolean dirty(){return baseline!=null&&!baseline.equals(read());}
    private List<String> values(AccountData d){return List.of(d.name(),d.email(),d.phone(),d.birthDate(),d.postalCode(),d.street(),d.number(),d.complement(),d.neighborhood(),d.city(),d.state(),d.weight(),d.emergencyName(),d.emergencyPhone());}
    private String changedFields(){
        var before=values(baseline);var after=values(read());var labels=new ArrayList<String>();int index=0;
        for(Node editor:editors.values()){
            if(!Objects.equals(before.get(index),after.get(index)))labels.add(((Label)((VBox)editor.getParent()).getChildren().getFirst()).getText().replace(" *",""));
            index++;
        }
        return String.join(", ",labels);
    }
    private boolean passwordDraft(){return !existing.getText().isEmpty()||!replacement.getText().isEmpty()||!confirm.getText().isEmpty();}
    private void changed(){
        if(filling||baseline==null)return;
        errors=AccountProfileService.validate(read());
        for(var entry:editors.entrySet()){
            var box=(VBox)entry.getValue().getParent();var label=(Label)box.getChildren().getLast();
            String error=errors.get(entry.getKey());label.setText(error==null?"":"Atenção: "+error);visible(label,error!=null);
            entry.getValue().pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("invalid"),error!=null);
            entry.getValue().setAccessibleHelp(error==null?"":error);
        }
        if(errors.isEmpty())visible(errorSummary,false);
        else{summaryText.setText("Revise "+errors.size()+" campo(s) indicado(s) abaixo antes de salvar.");visible(errorSummary,true);}
        visible(focusError,!errors.isEmpty());
        if(dirty())dismissSuccess();status.setText(dirty()?"Alterações ainda não salvas.":"Nenhuma alteração pendente.");refreshButtons();
    }
    private void refreshButtons(){
        boolean photoDisabled=busy||snapshot==null||personalTab.isDisable()||!profiles.isCurrent(stamp);
        avatarButton.setDisable(photoDisabled);changePhoto.setDisable(photoDisabled);saveProfile.setDisable(busy||baseline==null||!dirty()||!errors.isEmpty());cancelProfile.setDisable(busy||baseline==null||!dirty());save.setDisable(busy||snapshot==null);clearPassword.setDisable(busy||!passwordDraft());}
    @FXML private void focusFirstError(){
        tabs.getSelectionModel().select(personalTab);
        if(!errors.isEmpty()){Node editor=editors.get(errors.keySet().iterator().next());if(editor instanceof PhoneInput p)p.focusInput();else if(editor instanceof DatePicker d)d.getEditor().requestFocus();else editor.requestFocus();scrollTo(editor);}
    }
    private void scrollTo(Node editor){
        javafx.application.Platform.runLater(()->{
            for(Node node=root.getParent();node!=null;node=node.getParent())if(node instanceof ScrollPane scroll){
                var sceneBounds=editor.localToScene(editor.getBoundsInLocal());var bounds=scroll.getContent().sceneToLocal(sceneBounds);
                double range=scroll.getContent().getBoundsInLocal().getHeight()-scroll.getViewportBounds().getHeight();
                if(range>0)scroll.setVvalue(Math.max(0,Math.min(1,(bounds.getMinY()-20)/range)));break;
            }
        });
    }
    @FXML private void saveProfile(){saveProfile(null);}
    private void saveProfile(Runnable after){
        if(busy||snapshot==null)return;
        changed();if(!errors.isEmpty()){focusFirstError();UserFeedback.error(root,"Revise os campos indicados antes de salvar.");return;}
        if(!dirty()){if(after!=null)after.run();return;}
        AccountData input=read();long revision=snapshot.revision();busy(true,"Salvando dados pessoais…");
        AsyncAction.run(tabs,operation,()->profiles.save(stamp,revision,input),loaded->{
            if(!validScreen())return;fill(loaded);busy(false,"");onUpdated.accept(loaded.user());success("Dados pessoais atualizados com sucesso.");if(after!=null)after.run();
        },failure->{if(!validScreen())return;busy(false,"");showFailure(failure);});
    }
    @FXML private void cancelProfile(){if(!busy)load("Alterações descartadas. Os dados atuais foram recarregados.");}
    @FXML private void clearPassword(){clearSecrets();message.setText("Campos de senha limpos. Nenhuma senha foi alterada.");}
    private void clearSecrets(){existing.clear();replacement.clear();confirm.clear();passwordChanged();}
    private String passwordError(){
        if(!passwordDraft())return "";
        if(existing.getText().isEmpty())return "Informe a senha atual.";
        try{var policy=new PasswordService();if(snapshot!=null&&snapshot.user().role()==br.com.wadahouse.model.Role.ADMIN)policy.validateAdministrative(replacement.getText());else policy.validateNew(replacement.getText());}catch(IllegalArgumentException ex){return ex.getMessage();}
        if(!replacement.getText().equals(confirm.getText()))return "A confirmação da nova senha não confere.";
        if(existing.getText().equals(replacement.getText()))return "A nova senha deve ser diferente da atual.";
        return "";
    }
    private void passwordChanged(){passwordHint.setText(passwordError());refreshButtons();}
    @FXML private void savePassword(){
        if(busy||snapshot==null)return;
        String error=passwordDraft()?passwordError():"Preencha a senha atual, a nova senha e a confirmação.";
        if(!error.isEmpty()){clearSecrets();message.setText(error);UserFeedback.error(root,error);return;}
        String old=existing.getText(),next=replacement.getText(),confirmation=confirm.getText();
        clearSecrets();busy(true,"Atualizando a senha…");
        AsyncAction.run(tabs,message,()->{auth.changePassword(stamp,old,next,confirmation);return auth.requireUser();},user->{
            if(!validScreen())return;busy(false,"");clearSecrets();personalTab.setDisable(false);refreshButtons();instruction.setText("Confirme a senha atual para definir uma nova senha.");onUpdated.accept(user);success("Senha atualizada com sucesso.");message.setText("Senha atualizada com sucesso.");
        },failure->{if(!validScreen())return;busy(false,"");clearSecrets();UserFeedback.error(root,UserFeedback.description(failure));});
    }
    private void showFailure(Throwable failure){summaryText.setText(UserFeedback.description(failure));visible(focusError,!errors.isEmpty());visible(errorSummary,true);UserFeedback.error(root,UserFeedback.description(failure));}
    private void success(String text){successText.setText(text);visible(successBanner,true);}
    @FXML private void dismissSuccess(){visible(successBanner,false);}
    private void reflow(double width){
        for(var grid:List.of(basicGrid,addressGrid,emergencyGrid)){
            boolean narrow=width>0&&width<760;grid.getColumnConstraints().get(0).setPercentWidth(narrow?100:50);grid.getColumnConstraints().get(1).setPercentWidth(narrow?0:50);
            int index=0;for(Node child:grid.getChildren()){GridPane.setColumnIndex(child,narrow?0:index%2);GridPane.setRowIndex(child,narrow?index:index/2);index++;}
        }
    }
    /** Um único diálogo protege navegação, logout e fechamento da janela. */
    public void requestLeave(String destination,Runnable after){
        if(disposed)return;
        if(promptOpen)return;
        if(busy){operation.setText("Aguarde a operação em andamento antes de sair desta página.");return;}
        if(!dirty()&&!passwordDraft()){dispose();after.run();return;}
        promptOpen=true;
        var discard=new ButtonType("Descartar alterações",ButtonBar.ButtonData.NO);
        var stay=new ButtonType("Continuar editando",ButtonBar.ButtonData.CANCEL_CLOSE);
        var saveExit=new ButtonType("Salvar e sair",ButtonBar.ButtonData.YES);
        Alert dialog=new Alert(Alert.AlertType.CONFIRMATION,"",discard,stay,saveExit);
        dialog.initOwner(root.getScene().getWindow());dialog.setTitle("Alterações não salvas");dialog.setHeaderText("Você possui alterações ainda não salvas.");
        dialog.getDialogPane().setId("account-unsaved-dialog");
        dialog.setContentText("Destino: "+destination+".\n"+(dirty()?"Campos alterados: "+changedFields()+".\n":"")+(passwordDraft()?"Há campos de senha preenchidos. A senha só pode ser atualizada pela ação Atualizar senha. Para usar Salvar e sair, conclua ou limpe esses campos primeiro.\n":"")+"Descartar alterações remove apenas as modificações desta página.");
        dialog.getDialogPane().lookupButton(saveExit).setDisable(!dirty()||passwordDraft());
        ((Button)dialog.getDialogPane().lookupButton(stay)).setDefaultButton(true);
        dialog.setOnHidden(event->{promptOpen=false;var choice=dialog.getResult();if(choice==discard){dispose();after.run();}else if(choice==saveExit){saveProfile(()->{dispose();after.run();});}});
        dialog.show();
    }
    private void dispose(){disposed=true;clearSecrets();}

    private void showPhoto(Photo saved) {
        photoRevision=saved.revision();
        byte[] bytes=saved.bytes();
        Image image=bytes==null?null:new Image(new java.io.ByteArrayInputStream(bytes));
        photo.setImage(image);visible(photo,image!=null&&!image.isError());visible(initials,image==null||image.isError());
    }
    @FXML private void changeImageProfile() {
        if(busy||snapshot==null||!validScreen()||personalTab.isDisable())return;
        var chooser=new FileChooser();chooser.setTitle("Escolher foto do perfil");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Imagens PNG ou JPEG", "*.png","*.jpg","*.jpeg","*.PNG","*.JPG","*.JPEG"));
        var file=chooser.showOpenDialog(root.getScene().getWindow());
        if(file==null){success("Seleção de foto cancelada. Sua foto foi mantida.");return;}
        long revision=photoRevision;busy(true,"Salvando foto do perfil…");
        AsyncAction.run(tabs,operation,()->profiles.savePhoto(stamp,revision,file.toPath()),saved->{
            if(!validScreen())return;showPhoto(saved);onUpdated.accept(auth.requireUser());busy(false,"");success("Foto do perfil atualizada com sucesso. O formulário de dados pessoais é salvo separadamente.");
        },failure->{if(!validScreen())return;busy(false,"");showFailure(failure);});
    }
}
