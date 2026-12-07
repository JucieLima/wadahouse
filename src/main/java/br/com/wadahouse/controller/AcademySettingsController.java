package br.com.wadahouse.controller;

import br.com.wadahouse.model.AcademyData;
import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.AcademySettingsRepository.Snapshot;
import br.com.wadahouse.service.AcademySettingsService;
import br.com.wadahouse.service.BiometricDeviceManager;
import br.com.wadahouse.service.AuthorizationService;
import br.com.wadahouse.view.*;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

public final class AcademySettingsController {
    @FXML private Label systemInfo;
    private final AcademySettingsService service;
    private final BiometricDeviceManager devices;
    private final AuthorizationService authorization;
    private final br.com.wadahouse.service.BiometricKeyService keys;
    private boolean keyBusy;
    @FXML private VBox keySection;
    @FXML private Label keyState,keyPath,keyMessage;
    @FXML private Button keyInitialize;
    private final long stamp;
    private Snapshot baseline;
    private AcademyData baselineForm;
    private byte[] draftLogo;
    private boolean filling,busy,disposed,promptOpen,submitted;
    private final Set<String> touched=new HashSet<>();
    private final Map<String,Node> editors=new LinkedHashMap<>();
    private final Map<String,String> sectionFor=new HashMap<>();
    private Map<String,String> errors=Map.of();
    @FXML private ComboBox<VisualTheme> visualTheme;
    @FXML private Label themeResult;
    private boolean settingTheme;
    @FXML private VBox root,form,errorSummary,previewDetails,deviceSection;
    @FXML private HBox loading;
    @FXML private Label operation,status,updatedAt,summaryText,result,previewName,previewLegal,previewLocation,previewPhone,previewEmail,previewCnpj,zone;
    @FXML private Label deviceState,deviceModel,deviceSerial,devicePort,deviceFirmware,deviceSdk,deviceTimeout,deviceBuzzer,deviceMode,deviceTemplates,deviceMessage;
    @FXML private Label identificationErrors,addressErrors,contactErrors,operationsErrors,preferenceErrors;
    @FXML private TextField academyName,tradeName,legalName,responsible,street,houseNumber,complement,neighborhood,city,email,website,instagram,attendanceTarget,collectionTolerance;
    @FXML private MaskedTextField cnpj,postalCode,opensAt,closesAt;
    @FXML private DatePicker foundedOn;
    @FXML private ComboBox<String> state;
    @FXML private PhoneInput phone,whatsapp;
    @FXML private ToggleButton monday,tuesday,wednesday,thursday,friday,saturday,sunday;
    @FXML private GridPane identificationGrid,addressGrid,contactGrid,operationGrid,bottomGrid,identityCard;
    @FXML private Button save,cancel,retry,removeLogo,deviceTest,deviceIdentify,deviceInfo,deviceReconnect;
    @FXML private CheckBox soundEnabled;
    @FXML private ComboBox<br.com.wadahouse.model.EnrollmentStrategy> enrollmentStrategy;
    @FXML private Slider soundVolume;
    @FXML private Label soundVolumeText;
    @FXML private ImageView logo;
    @FXML private StackPane defaultLogo;
    private javafx.animation.Timeline deviceUpdates;
    private final DateTimeFormatter dateFormat=DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);

    public AcademySettingsController(AcademySettingsService service,BiometricDeviceManager devices,AuthorizationService authorization,br.com.wadahouse.service.BiometricKeyService keys){
        this.service=service;this.devices=devices;this.authorization=authorization;this.keys=keys;stamp=service.sessionStamp();
    }
    @FXML private void initialize(){
        systemInfo.setText("WadaHouse • "+service.applicationVersion()+"\nJava "+System.getProperty("java.version")+" • Windows / JavaFX 21");
        settingTheme=true;visualTheme.getItems().setAll(VisualTheme.values());visualTheme.setValue(ThemeManager.current().theme());settingTheme=false;
        themeResult.setText(ThemeManager.current().warning());
        editors.put("name",academyName);editors.put("tradeName",tradeName);editors.put("legalName",legalName);editors.put("cnpj",cnpj);
        editors.put("foundedOn",foundedOn);editors.put("responsible",responsible);editors.put("postalCode",postalCode);editors.put("street",street);
        editors.put("number",houseNumber);editors.put("complement",complement);editors.put("neighborhood",neighborhood);editors.put("city",city);editors.put("state",state);
        editors.put("phone",phone);editors.put("whatsapp",whatsapp);editors.put("email",email);editors.put("website",website);editors.put("instagram",instagram);
        editors.put("opensAt",opensAt);editors.put("closesAt",closesAt);editors.put("attendanceTarget",attendanceTarget);editors.put("collectionTolerance",collectionTolerance);
        state.getItems().setAll("","AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS","MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO");
        BrazilianDates.configure(foundedOn);
        for(var entry:editors.entrySet()){
            String key=entry.getKey();Node editor=entry.getValue();var box=(VBox)editor.getParent();
            Label label=(Label)box.getChildren().getFirst();label.setLabelFor(editor);editor.setAccessibleText(label.getText());
            sectionFor.put(key,editorSection(editor));
            if(editor instanceof TextInputControl field)field.textProperty().addListener((o,a,b)->changed());
            if(editor instanceof PhoneInput field){
                field.textProperty().addListener((o,a,b)->changed());
                for(Node input:field.lookupAll(".text-field"))input.focusedProperty().addListener((o,a,b)->{if(!b&&!filling){touched.add(key);changed();}});
            }else editor.focusedProperty().addListener((o,a,b)->{if(!b&&!filling){touched.add(key);changed();}});
        }
        foundedOn.getEditor().textProperty().addListener((o,a,b)->changed());state.valueProperty().addListener((o,a,b)->changed());
        for(var day:dayButtons())day.selectedProperty().addListener((o,a,b)->changed());
        root.widthProperty().addListener((o,a,b)->reflow(b.doubleValue()));
        operationGrid.widthProperty().addListener((o,a,b)->layoutGrid(operationGrid,b.doubleValue()<540));
        for(Label label:List.of(previewLocation,previewPhone,previewEmail,previewCnpj))
            label.maxWidthProperty().bind(javafx.beans.binding.Bindings.max(0,previewDetails.widthProperty().subtract(36)));
        zone.setText("Fuso em uso: "+service.zone().getId());
        boolean canManageDevices=authorization.can(Permission.MANAGE_BIOMETRICS);
        boolean canManageKey=canManageDevices&&authorization.can(Permission.MANAGE_ACADEMY_SETTINGS);
        visible(keySection,canManageKey);
        if(canManageKey)refreshKey();
        visible(deviceSection,canManageDevices);
        if(canManageDevices){
            renderDevice(devices.snapshot());
            deviceUpdates=new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.millis(500),e->renderDevice(devices.snapshot())));
            deviceUpdates.setCycleCount(javafx.animation.Animation.INDEFINITE);deviceUpdates.play();
            deviceTest.setOnAction(e->deviceAction(deviceTest,"Testando comunicação…",devices::testCommunication,
                    snapshot->{renderDevice(snapshot);deviceMessage.setText("Comunicação confirmada com o equipamento informado.");}));
            deviceIdentify.setOnAction(e->deviceAction(deviceIdentify,"Aguardando digital para diagnóstico…",devices::testIdentification,
                    identification->deviceMessage.setText(switch(identification.status()){
                        case IDENTIFIED, INACTIVE_STUDENT -> "Aluno reconhecido: "+(identification.student()==null?"—":identification.student().fullName());
                        case UNASSOCIATED -> "Digital reconhecida, sem aluno associado. ID no leitor: "+identification.templateId();
                        case NOT_RECOGNIZED -> "Digital não reconhecida pelo leitor.";
                    }+". Nenhuma presença ou vínculo foi alterado.")));
            deviceInfo.setOnAction(e->deviceAction(deviceInfo,"Consultando informações do equipamento…",devices::refresh,
                    snapshot->{renderDevice(snapshot);deviceMessage.setText("Informações lidas do equipamento.");}));
            deviceReconnect.setOnAction(e->deviceAction(deviceReconnect,"Reconectando ao leitor…",devices::reconnect,
                    snapshot->{renderDevice(snapshot);deviceMessage.setText("Conexão restabelecida com o equipamento informado.");}));
        }
        enrollmentStrategy.getItems().setAll(br.com.wadahouse.model.EnrollmentStrategy.MANAGED);
        enrollmentStrategy.valueProperty().addListener((o,a,b)->changed());
        soundEnabled.selectedProperty().addListener((o,a,b)->changed());
        soundVolume.valueProperty().addListener((o,a,b)->{soundVolumeText.setText(Math.round(b.doubleValue())+"%");changed();});
        soundVolumeText.setText("50%");
        reload();
    }
    @FXML private void changeVisualTheme(){
        if(settingTheme || visualTheme.getValue()==null || visualTheme.getValue()==ThemeManager.current().theme())return;
        var selected=visualTheme.getValue();
        AsyncAction.run(visualTheme,themeResult,()->{authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);ThemeManager.current().persist(selected);return selected;},saved->{
            ThemeManager.current().apply(saved);themeResult.setText("Identidade visual aplicada e salva: "+saved+".");
        },failure->{settingTheme=true;visualTheme.setValue(ThemeManager.current().theme());settingTheme=false;themeResult.setText(UserFeedback.description(failure));});
    }
    private String editorSection(Node editor){
        if(editor==attendanceTarget || editor==collectionTolerance)return "preferences";
        for(Node p=editor.getParent();p!=null;p=p.getParent()){
            if(p==identificationGrid)return "identification";if(p==addressGrid)return "address";if(p==contactGrid)return "contact";
        }
        return "operations";
    }
    private List<ToggleButton> dayButtons(){return List.of(monday,tuesday,wednesday,thursday,friday,saturday,sunday);}
    private void visible(Node node,boolean value){node.setVisible(value);node.setManaged(value);}
    private boolean validScreen(){
        if(disposed)return false;
        if(service.isCurrent(stamp))return true;
        busy=false;visible(loading,false);form.setDisable(true);notice("Sua sessão mudou. Saia da conta e entre novamente para continuar.",true);return false;
    }
    private void busy(boolean value,String text){busy=value;form.setDisable(value||baseline==null);operation.setText(text);visible(loading,value);refreshButtons();}
    @FXML private void reload(){load(null);}
    private void load(String message){
        if(busy||disposed)return;
        busy(true,"Carregando configurações…");visible(retry,false);
        AsyncAction.run(form,operation,()->service.load(stamp),saved->{
            if(!validScreen())return;fill(saved);busy(false,"");if(message!=null)notice(message,false);
        },failure->{if(!validScreen())return;busy(false,"");visible(retry,true);failure(failure,"Não foi possível carregar as configurações. Tente novamente.");});
    }
    private void fill(Snapshot saved){
        filling=true;baseline=saved;enrollmentStrategy.setValue(br.com.wadahouse.model.EnrollmentStrategy.MANAGED);soundEnabled.setSelected(saved.sound().enabled());soundVolume.setValue(saved.sound().volume());collectionTolerance.setText(Integer.toString(saved.collectionTolerance()));var d=saved.data();draftLogo=saved.logo();
        academyName.setText(d.name());tradeName.setText(d.tradeName());legalName.setText(d.legalName());cnpj.setText(d.cnpj());
        foundedOn.setValue(d.foundedOn().isEmpty()?null:LocalDate.parse(d.foundedOn()));foundedOn.getEditor().setText(foundedOn.getConverter().toString(foundedOn.getValue()));responsible.setText(d.responsible());
        postalCode.setText(d.postalCode());street.setText(d.street());houseNumber.setText(d.number());complement.setText(d.complement());
        neighborhood.setText(d.neighborhood());city.setText(d.city());state.setValue(d.state());phone.setText(d.phone());whatsapp.setText(d.whatsapp());
        email.setText(d.email());website.setText(d.website());instagram.setText(d.instagram());opensAt.setText(d.opensAt());closesAt.setText(d.closesAt());attendanceTarget.setText(d.attendanceTarget());
        for(int i=0;i<7;i++)dayButtons().get(i).setSelected(d.days().contains(DayOfWeek.of(i+1)));
        updatedAt.setText(saved.updatedAt()==null?"Cadastro institucional ainda não salvo.":"Última atualização: "+DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm").withZone(service.zone()).format(Instant.parse(saved.updatedAt())));
        baselineForm=read();touched.clear();submitted=false;filling=false;visible(result,false);showLogo();changed();reflow(root.getWidth());
    }
    private AcademyData read(){
        String date=foundedOn.getEditor().getText();
        try{date=date==null||date.isBlank()?"":LocalDate.parse(date,dateFormat).toString();}catch(DateTimeException ignored){/* O serviço informa o erro sem apagar a entrada. */}
        Set<DayOfWeek> days=EnumSet.noneOf(DayOfWeek.class);for(int i=0;i<7;i++)if(dayButtons().get(i).isSelected())days.add(DayOfWeek.of(i+1));
        return new AcademyData(academyName.getText(),tradeName.getText(),legalName.getText(),cnpj.getText(),date,responsible.getText(),postalCode.getText(),street.getText(),houseNumber.getText(),complement.getText(),neighborhood.getText(),city.getText(),state.getValue(),phone.getText(),whatsapp.getText(),email.getText(),website.getText(),instagram.getText(),opensAt.getText(),closesAt.getText(),attendanceTarget.getText(),days);
    }
    @FXML private void testSound(){
        if(busy||baseline==null||!validScreen())return;
        try{service.testSound(stamp,soundDraft());notice(!soundDraft().enabled()?"Habilite os efeitos sonoros para testar.":soundDraft().volume()==0?"Aumente o volume para ouvir o teste.":"Teste de som solicitado com o volume da prévia. Salve para aplicar as preferências.",false);}
        catch(RuntimeException failure){failure(failure,"Não foi possível testar o som. Confira a saída de áudio.");}
    }
    private void renderDevice(BiometricDeviceManager.DeviceSnapshot device){
        if(deviceSection==null || disposed)return;
        deviceState.setText(device.message()==null?state(device):device.message());
        deviceModel.setText(value(device.model()));
        deviceSerial.setText(value(device.serial()));
        devicePort.setText(value(device.port()));
        deviceFirmware.setText(value(device.firmware()));
        deviceSdk.setText(value(device.sdkVersion()));
        deviceTimeout.setText(value(device.captureTimeout()));
        deviceBuzzer.setText(value(device.buzzer()));
        deviceMode.setText(value(device.mode()));
        deviceTemplates.setText(device.queriedAt()==null?"Não consultado":Integer.toString(device.templateCount())+" digital(is) no equipamento");
    }
    @FXML private void refreshKey(){keyAction(()->keys.status(stamp));}
    @FXML private void initializeKey(){
        if(keyBusy||!validScreen())return;
        var create=new ButtonType("Inicializar chave",ButtonBar.ButtonData.OK_DONE);
        var dismiss=new ButtonType("Cancelar",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"Criar a primeira chave desta instalação? Guarde uma cópia de segurança protegida e separada do banco. A aplicação verificará novamente se há dados ou evidências anteriores antes de criar o arquivo.",create,dismiss);
        dialog.setTitle("Inicializar chave biométrica");dialog.setHeaderText("Primeira chave da instalação");dialog.initOwner(root.getScene().getWindow());dialog.getDialogPane().setId("academy-key-initialize-dialog");
        promptOpen=true;
        dialog.setOnHidden(e->{promptOpen=false;if(dialog.getResult()==create)keyAction(()->keys.initialize(stamp));else keyMessage.setText("Inicialização cancelada. Nenhuma chave foi criada.");});dialog.show();
    }
    @FXML private void locateKey(){
        if(keyBusy||!validScreen())return;
        var chooser=new FileChooser();chooser.setTitle("Localizar chave biométrica existente");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Arquivos de chave","*.key"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Todos os arquivos","*.*"));
        var selected=chooser.showOpenDialog(root.getScene().getWindow());
        if(selected==null){keyMessage.setText("Seleção cancelada. A chave atual foi mantida.");return;}
        selectKey(selected.toPath());
    }
    /** Native chooser boundary: captures only the selected path; never reads key data on the FX thread. */
    public void selectKey(Path path){keyAction(()->keys.locate(stamp,path));}
    private void keyAction(Callable<br.com.wadahouse.service.BiometricKeyService.Status> work){
        if(keyBusy||!validScreen()||!keySection.isVisible())return;
        keyBusy=true;keyState.setText("Verificando chave…");
        AsyncAction.run(keySection,keyMessage,work,status->{
            keyBusy=false;if(!validScreen())return;
            keyState.setText(switch(status.state()){
                case AVAILABLE->"Disponível";case MISSING->"Ausente";case INVALID->"Inválida";case INSECURE_PERMISSIONS->"Permissões inadequadas";
            });
            keyPath.setText(status.path());keyMessage.setText(status.message());keyInitialize.setDisable(!status.canInitialize());
        },failure->{
            keyBusy=false;if(!validScreen())return;keyState.setText("Verificação não concluída");keyInitialize.setDisable(true);
            String text=UserFeedback.description(failure);keyMessage.setText(text);UserFeedback.error(root,text);
        });
    }
    private static String state(BiometricDeviceManager.DeviceSnapshot device){
        return switch(device.state()){
            case WAITING->"Ativo — aguardando digital";case STARTING,RESUMING->"Conectando ao leitor";
            case PREPARING_EXCLUSIVE,EXCLUSIVE_OPERATION->"Leitor temporariamente ocupado";
            case PAUSED,PAUSING->"Monitoramento pausado";case STOPPING->"Parando — liberando leitor";
            case STOPPED->"Monitor parado";case DISCONNECTED->"Desconectado — tentando reconectar";
            case REVOKED->"Sessão revogada";case ERROR->"Operação interrompida";
        };
    }
    private static String value(String text){return text==null||text.isBlank()?"Não consultado":text;}
    private <T>void deviceAction(Button button,String notice,Callable<T> work,Consumer<T> success){
        if(busy||!validScreen())return;
        deviceMessage.setText(notice);
        AsyncAction.run(button,deviceMessage,work,result->{
            if(!validScreen())return;success.accept(result);
        },failure->{
            if(!validScreen())return;
            String text=UserFeedback.description(failure);deviceMessage.setText(text);UserFeedback.error(root,text);
        });
    }
    private br.com.wadahouse.model.SoundPreferences soundDraft(){return new br.com.wadahouse.model.SoundPreferences(soundEnabled.isSelected(),(int)Math.round(soundVolume.getValue()));}
    private boolean dirty(){return baselineForm!=null&&(enrollmentStrategy.getValue()!=br.com.wadahouse.model.EnrollmentStrategy.MANAGED||!baseline.sound().equals(soundDraft())||!baselineForm.equals(read())||!Arrays.equals(baseline.logo(),draftLogo)||!collectionTolerance.getText().equals(Integer.toString(baseline.collectionTolerance())));}
    private void changed(){
        if(filling||baseline==null)return;
        if(dirty())visible(result,false);
        errors=new LinkedHashMap<>(AcademySettingsService.validate(read()));
        try{int tolerance=Integer.parseInt(collectionTolerance.getText());if(tolerance<1||tolerance>100)throw new NumberFormatException();}
        catch(NumberFormatException failure){errors.put("collectionTolerance","Informe um percentual inteiro de 1 a 100%.");}
        for(var entry:editors.entrySet()){
            Node editor=entry.getValue();var box=(VBox)editor.getParent();var label=(Label)box.getChildren().getLast();
            String error=submitted||touched.contains(entry.getKey())?errors.get(entry.getKey()):null;
            label.setText(error==null?"":"Atenção: "+error);visible(label,error!=null);editor.setAccessibleHelp(error==null?"":error);
            editor.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("invalid"),error!=null);
        }
        visible(errorSummary,submitted&&!errors.isEmpty());summaryText.setText("Revise "+errors.size()+" campo(s) indicado(s) antes de salvar as configurações.");
        for(var entry:Map.of("identification",identificationErrors,"address",addressErrors,"contact",contactErrors,"operations",operationsErrors,"preferences",preferenceErrors).entrySet()){
            long count=errors.keySet().stream().filter(k->entry.getKey().equals(sectionFor.get(k))&&(submitted||touched.contains(k))).count();
            entry.getValue().setText(count+" campo(s) para corrigir nesta seção.");visible(entry.getValue(),count>0);
        }
        status.setText(dirty()?"Alterações ainda não salvas.":baseline.updatedAt()==null?"Preencha os dados da academia para iniciar o cadastro.":"Nenhuma alteração pendente. Configurações salvas localmente.");
        previewName.setText(academyName.getText().isBlank()?"Sua academia":academyName.getText());
        previewLegal.setText(legalName.getText());visible(previewLegal,!legalName.getText().isBlank());
        previewLocation.setText(String.join(" • ",java.util.stream.Stream.of(city.getText(),state.getValue()).filter(s->s!=null&&!s.isBlank()).toList()));
        visible(previewLocation,!previewLocation.getText().isBlank());
        previewPhone.setText(phone.getText());visible(previewPhone,!phone.getText().isBlank());previewEmail.setText(email.getText());visible(previewEmail,!email.getText().isBlank());
        previewCnpj.setText("CNPJ: "+cnpj.getText());visible(previewCnpj,!cnpj.getText().isBlank());refreshButtons();
    }
    private void refreshButtons(){save.setDisable(busy||baseline==null||!dirty());cancel.setDisable(busy||baseline==null||!dirty());removeLogo.setDisable(busy||draftLogo==null);visible(removeLogo,draftLogo!=null);}
    @FXML private void save(){save(null);}
    private void save(Runnable after){
        if(busy||baseline==null||!validScreen())return;
        submitted=true;changed();if(!errors.isEmpty()){focusFirstError();return;}
        if(!dirty()){if(after!=null)after.run();return;}
        AcademyData data=read();byte[] image=draftLogo==null?null:draftLogo.clone();long revision=baseline.revision();int tolerance=Integer.parseInt(collectionTolerance.getText());
        var sound=soundDraft();var strategy=enrollmentStrategy.getValue();
        busy(true,"Salvando configurações…");
        AsyncAction.run(form,operation,()->service.save(stamp,revision,data,image,tolerance,sound,strategy),saved->{
            if(!validScreen())return;fill(saved);busy(false,"");notice("Configurações da academia salvas com sucesso.",false);if(after!=null)after.run();
        },failure->{if(!validScreen())return;busy(false,"");failure(failure,"Não foi possível salvar as configurações. Seu rascunho foi mantido. Tente novamente.");});
    }
    @FXML private void cancel(){
        if(busy||!dirty()||promptOpen)return;
        promptOpen=true;var discard=new ButtonType("Descartar alterações",ButtonBar.ButtonData.OK_DONE);
        var dialog=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"Descartar as alterações dos dados e do logotipo da academia e recarregar o cadastro salvo?",discard,ButtonType.CANCEL);
        dialog.setTitle("Cancelar alterações");dialog.setHeaderText("Configurações da academia");dialog.initOwner(root.getScene().getWindow());dialog.getDialogPane().setId("academy-cancel-dialog");
        dialog.setOnHidden(e->{promptOpen=false;if(dialog.getResult()==discard)load("Alterações descartadas. As configurações salvas foram recarregadas.");});dialog.show();
    }
    @FXML private void chooseLogo(){
        if(busy||!validScreen())return;
        var chooser=new FileChooser();chooser.setTitle("Alterar logotipo da academia");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG ou JPG (até 5 MB)","*.png","*.jpg","*.jpeg","*.PNG","*.JPG","*.JPEG"));
        var file=chooser.showOpenDialog(root.getScene().getWindow());
        if(file==null){notice("Seleção cancelada. O logotipo foi mantido.",false);return;}selectLogo(file.toPath());
    }
    /** Recebe a seleção do arquivo; a imagem só será persistida junto ao formulário. */
    public void selectLogo(Path path){
        if(busy||baseline==null||!validScreen())return;
        busy(true,"Carregando logotipo…");
        AsyncAction.run(form,operation,()->service.prepareLogo(stamp,path),image->{
            if(!validScreen())return;draftLogo=image;showLogo();busy(false,"");changed();notice("Prévia do logotipo atualizada. Salve as configurações para confirmar.",false);
        },failure->{if(!validScreen())return;busy(false,"");failure(failure,"Não foi possível carregar o logotipo. Escolha outro arquivo PNG ou JPG.");});
    }
    @FXML private void removeLogo(){if(busy)return;draftLogo=null;showLogo();changed();notice("Logotipo removido da prévia. Salve para confirmar ou cancele as alterações para restaurar.",false);}
    private void showLogo(){logo.setImage(draftLogo==null?null:new Image(new ByteArrayInputStream(draftLogo)));visible(logo,draftLogo!=null);visible(defaultLogo,draftLogo==null);refreshButtons();}
    private void failure(Throwable failure,String fallback){String text=failure instanceof org.springframework.dao.DataAccessException?fallback:UserFeedback.description(failure);notice(text,true);}
    private void notice(String text,boolean error){result.setText(text);result.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("failure"),error);visible(result,true);}
    @FXML private void focusFirstError(){
        if(errors.isEmpty())return;Node editor=editors.get(errors.keySet().iterator().next());
        if(editor instanceof PhoneInput p)p.focusInput();else if(editor instanceof DatePicker d)d.getEditor().requestFocus();else editor.requestFocus();scrollTo(editor);
    }
    private void scrollTo(Node editor){Platform.runLater(()->{
        for(Node p=root.getParent();p!=null;p=p.getParent())if(p instanceof ScrollPane scroll){
            var bounds=scroll.getContent().sceneToLocal(editor.localToScene(editor.getBoundsInLocal()));double range=scroll.getContent().getBoundsInLocal().getHeight()-scroll.getViewportBounds().getHeight();
            if(range>0)scroll.setVvalue(Math.max(0,Math.min(1,(bounds.getMinY()-20)/range)));break;
        }
    });}
    private void reflow(double width){
        boolean narrow=width>0&&width<760;
        for(var grid:List.of(identificationGrid,addressGrid,contactGrid,operationGrid,bottomGrid,identityCard)){
            layoutGrid(grid,grid==operationGrid?grid.getWidth()<540:narrow);
        }
    }
    private void layoutGrid(GridPane grid,boolean narrow){
        grid.getColumnConstraints().get(0).setPercentWidth(narrow?100:50);grid.getColumnConstraints().get(1).setPercentWidth(narrow?0:50);
        int i=0;for(var child:grid.getChildren()){GridPane.setColumnIndex(child,narrow?0:i%2);GridPane.setRowIndex(child,narrow?i:i/2);i++;}
    }
    private MaintenanceController maintenance;
    public void attachMaintenance(MaintenanceController controller){maintenance=controller;}
    public void requestLeave(String destination,Runnable after){
        if(disposed||promptOpen)return;
        if(busy||keyBusy){notice("Aguarde a operação em andamento antes de sair desta página.",false);return;}
        if(maintenance!=null)maintenance.requestLeave(destination,()->requestLeaveAcademy(destination,after));else requestLeaveAcademy(destination,after);
    }
    private void requestLeaveAcademy(String destination,Runnable after){
        if(disposed||promptOpen)return;
        if(busy||keyBusy){notice("Aguarde a operação em andamento antes de sair desta página.",false);return;}
        if(!dirty()){dispose();after.run();return;}
        promptOpen=true;var save=new ButtonType("Salvar e continuar",ButtonBar.ButtonData.YES);var discard=new ButtonType("Descartar alterações",ButtonBar.ButtonData.NO);var stay=new ButtonType("Continuar editando",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"Há alterações nos dados ou no logotipo da academia. Destino: "+destination+".",save,discard,stay);
        dialog.setTitle("Alterações não salvas");dialog.setHeaderText("Configurações da academia");dialog.initOwner(root.getScene().getWindow());dialog.getDialogPane().setId("academy-unsaved-dialog");
        ((Button)dialog.getDialogPane().lookupButton(stay)).setDefaultButton(true);
        dialog.setOnHidden(e->{promptOpen=false;if(dialog.getResult()==discard){dispose();after.run();}else if(dialog.getResult()==save)save(()->{dispose();after.run();});});dialog.show();
    }
    private void dispose(){disposed=true;if(maintenance!=null)maintenance.dispose();if(deviceUpdates!=null)deviceUpdates.stop();}
}
