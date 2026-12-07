package br.com.wadahouse.controller;

import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import org.springframework.context.annotation.Scope;
import static br.com.wadahouse.view.ViewBindings.column;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.BiometricException;
import br.com.wadahouse.service.biometric.EnrollmentSession;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public final class StudentBiometricController {
    private static final List<String> FINGERS = List.of("Polegar direito", "Indicador direito", "Médio direito",
            "Anelar direito", "Mínimo direito", "Polegar esquerdo", "Indicador esquerdo", "Médio esquerdo",
            "Anelar esquerdo", "Mínimo esquerdo");
    private final StudentBiometricService service;
    private final BiometricDeviceManager manager;
    private final AuthorizationService authorization;
    private final SessionService session;

    @org.springframework.beans.factory.annotation.Autowired private BiometricNotificationService notificationService;
    @FXML private TableView<br.com.wadahouse.repository.BiometricNotificationRepository.Notification> notifications;
    @FXML private TableColumn<br.com.wadahouse.repository.BiometricNotificationRepository.Notification,String> notificationDate,notificationType,notificationDescription;
    @FXML private TableColumn<br.com.wadahouse.repository.BiometricNotificationRepository.Notification,br.com.wadahouse.repository.BiometricNotificationRepository.Notification> notificationActions;
    @FXML private Label notificationMessage;
    @FXML private VBox root;
    @FXML private VBox notificationPane;
    public VBox notificationsPane(){return notificationPane;}
    @FXML private ComboBox<BiometricNotificationService.Category> notificationFilter;
    private List<br.com.wadahouse.repository.BiometricNotificationRepository.Notification> allNotifications=List.of();
    @FXML private TableColumn<StudentBiometricService.Listed,StudentBiometricService.Listed> associationActions;
    @FXML private TableColumn<StudentBiometricService.DeviceTemplate,StudentBiometricService.DeviceTemplate> deviceActions;
    @FXML private Label readerInfo,inventoryStamp;
    private java.time.Instant inventoryAt;
    private boolean inspected;
    private boolean communicationFailed;
    private EnrollmentDialogController enrollmentDialog;
    @FXML private Label status,selection,message,result,associationPlaceholder,devicePlaceholder;
    @FXML private TableView<StudentBiometricService.Listed> table;
    @FXML private TableView<StudentBiometricService.DeviceTemplate> deviceTable;
    @FXML private ComboBox<String> finger;
    @FXML private Button refresh,enroll;
    private EnrollmentSession enrollmentSession;
    private long enrollmentSequence;
    private Consumer<Boolean> lockStudentControls=locked -> { };
    private final long sessionAtCreation;
    @FXML private TableColumn<StudentBiometricService.Listed,String> fingerColumn,templateColumn,verificationColumn;
    @FXML private TableColumn<StudentBiometricService.DeviceTemplate,String> deviceIdColumn,deviceStudentColumn,deviceFingerColumn,deviceStatusColumn;
    private Student selected;
    private boolean busy, retired, prepareCanceled;
    private long localQuerySequence;
    private javafx.animation.Timeline statusUpdates;

    public StudentBiometricController(StudentBiometricService service,BiometricDeviceManager manager,
            AuthorizationService authorization,SessionService session){
        this.service=service;this.manager=manager;this.authorization=authorization;this.session=session;
        sessionAtCreation=session.generation();
    }
    public void setLockStudentControls(Consumer<Boolean> callback){lockStudentControls=callback;}
    private static String categoryText(br.com.wadahouse.repository.BiometricNotificationRepository.Notification n){
        return BiometricNotificationService.category(n)==BiometricNotificationService.Category.CANCELED?"Cancelamento":n.type();
    }
    private void filterNotifications(){
        var category=notificationFilter.getValue();
        notifications.getItems().setAll(allNotifications.stream().filter(n->category==null||category==BiometricNotificationService.Category.ALL||category==BiometricNotificationService.category(n)).toList());
    }
    private Button rowButton(String text,String icon,String id,Runnable work){
        var button=new Button(text,new org.kordamp.ikonli.javafx.FontIcon(icon));button.getStyleClass().add("compact-button");button.setId(id);button.setTooltip(new Tooltip(text));button.setOnAction(e->work.run());return button;
    }
    private void configureRowActions(){
        associationActions.setCellValueFactory(c->new javafx.beans.property.ReadOnlyObjectWrapper<>(c.getValue()));
        associationActions.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(StudentBiometricService.Listed row,boolean empty){super.updateItem(row,empty);setText(null);setGraphic(null);if(empty||row==null)return;
                var button=rowButton("Desvincular","mdi2l-link-off","biometric-unlink-"+row.association().templateId(),()->unlinkAction(row));
                button.disableProperty().bind(table.disabledProperty());
                var details=rowButton("Ver detalhes","mdi2i-information-outline","biometric-details-"+row.association().templateId(),()->detailsAction(row));details.disableProperty().bind(table.disabledProperty());
                setGraphic(new HBox(8,details,button));
            }
        });
        deviceActions.setCellValueFactory(c->new javafx.beans.property.ReadOnlyObjectWrapper<>(c.getValue()));
        deviceActions.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(StudentBiometricService.DeviceTemplate row,boolean empty){super.updateItem(row,empty);setText(null);setGraphic(null);if(empty||row==null)return;
                var link=rowButton("Vincular","mdi2l-link-variant","biometric-link-"+row.templateId(),()->linkAction(row));
                link.disableProperty().bind(enroll.disabledProperty());link.setVisible(row.association()==null);link.setManaged(link.isVisible());
                var delete=rowButton("Excluir","mdi2d-delete-outline","biometric-delete-"+row.templateId(),()->deleteAction(row));
                delete.getStyleClass().add("destructive-button");delete.disableProperty().bind(deviceTable.disabledProperty());setGraphic(new HBox(6,link,delete));
            }
        });
    }
    @FXML private void initialize(){
        br.com.wadahouse.view.BrazilianDates.chronological(notificationDate);
        column(notificationDate,n->br.com.wadahouse.view.BrazilianDates.instant(n.at(),service.academyZone()));
        column(notificationType,n->categoryText(n));
        notificationType.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(String text,boolean empty){super.updateItem(text,empty);setText(empty?null:text);setGraphic(empty?null:new org.kordamp.ikonli.javafx.FontIcon(text.startsWith("Falha")?"mdi2a-alert-circle-outline":text.startsWith("Cancelamento")?"mdi2c-cancel":"mdi2i-information-outline"));}
        });
        notificationFilter.getItems().setAll(BiometricNotificationService.Category.values());notificationFilter.getSelectionModel().selectFirst();
        notificationFilter.valueProperty().addListener((o,a,b)->filterNotifications());
        column(notificationDescription,br.com.wadahouse.repository.BiometricNotificationRepository.Notification::description);
        notificationActions.setCellValueFactory(c->new javafx.beans.property.ReadOnlyObjectWrapper<>(c.getValue()));
        notificationActions.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(br.com.wadahouse.repository.BiometricNotificationRepository.Notification row,boolean empty){super.updateItem(row,empty);setText(null);setGraphic(null);if(empty||row==null)return;
                Button details=new Button("Ver detalhes",new org.kordamp.ikonli.javafx.FontIcon("mdi2i-information-outline"));
                Button remove=new Button("Excluir",new org.kordamp.ikonli.javafx.FontIcon("mdi2d-delete-outline"));
                details.getStyleClass().add("compact-button");remove.getStyleClass().addAll("compact-button","destructive-button");
                details.setOnAction(e->{var alert=new br.com.wadahouse.view.AppDialog(Alert.AlertType.INFORMATION);alert.setTitle("Detalhes da notificação");alert.setHeaderText(categoryText(row)+" • "+br.com.wadahouse.view.BrazilianDates.instant(row.at(),service.academyZone()));alert.initOwner(root.getScene().getWindow());TextArea text=FxmlViews.load("/fxml/components/diagnostic-details.fxml",null);text.setText("Tipo registrado: "+row.type()+"\n\n"+row.details());text.setEditable(false);alert.getDialogPane().setContent(text);alert.showAndWait();});
                remove.setOnAction(e->notificationWork(()->{notificationService.dismiss(row.id());return notificationService.list();},"Notificação excluída."));
                setGraphic(new HBox(8,details,remove));
            }
        });
        finger.getItems().setAll(FINGERS);
        configureRowActions();
        column(fingerColumn,row -> row.association().fingerLabel());

        column(templateColumn,row -> Long.toString(row.association().templateId()));
        column(verificationColumn,row -> switch (row.presence()) {
                case PRESENT -> "Última conferência: presente";
                case MISSING -> "Última conferência: ausente";
                case NOT_CHECKED -> "Não conferido";
            });
        column(deviceIdColumn,row -> Long.toString(row.templateId()));
        column(deviceStudentColumn,row -> row.student() == null ? "Sem vínculo local" : row.student().fullName());
        column(deviceFingerColumn,row -> row.association() == null || row.association().fingerLabel().isBlank()
                    ? "Não informado" : row.association().fingerLabel());
        column(deviceStatusColumn,row -> row.student() == null ? "Disponível para vínculo"
                    : row.student().active() ? "Aluno ativo" : "Aluno inativo");
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateButtons());
        deviceTable.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateButtons());

        root.sceneProperty().addListener((o, old, scene) -> {
            if (old != null && scene == null) {
                prepareCanceled = true;
                if (busy){manager.cancelRequest();requestCancel();}
                retired = true;
                if (statusUpdates != null) statusUpdates.stop();
                if(enrollmentDialog!=null)enrollmentDialog.retire();
                table.getItems().clear(); deviceTable.getItems().clear(); result.setText("");
            }
        });
        if(authorization.can(Permission.MANAGE_BIOMETRICS)){
            statusUpdates=new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.millis(500),e->showDeviceState()));
            statusUpdates.setCycleCount(javafx.animation.Animation.INDEFINITE);statusUpdates.play();showDeviceState();
        }
        updateButtons();
    }
    public void activate(){if(!inspected && service.enabled() && authorization.can(Permission.MANAGE_BIOMETRICS)){inspected=true;loadDevice();}}
    public void activateNotifications(){if(authorization.can(Permission.MANAGE_BIOMETRICS))refreshNotifications();}

    @FXML private void refreshNotifications(){notificationWork(notificationService::list,"Notificações atualizadas.");}
    @FXML private void clearNotifications(){
        if(allNotifications.isEmpty()){notificationMessage.setText("Não há notificações para limpar.");return;}
        long through=allNotifications.stream().mapToLong(br.com.wadahouse.repository.BiometricNotificationRepository.Notification::id).max().orElse(0);
        if(confirm("Limpar notificações","Excluir todas as notificações do histórico global, inclusive de outras categorias? Digitais, alunos, frequências e auditoria serão preservados."))notificationWork(()->{notificationService.clear(through);return notificationService.list();},"Notificações limpas.");
    }
    private void notificationWork(Callable<List<br.com.wadahouse.repository.BiometricNotificationRepository.Notification>> work,String result){
        AsyncAction.run(notifications,notificationMessage,work,rows->{if(!retired&&currentSession()){allNotifications=List.copyOf(rows);filterNotifications();notificationMessage.setText(result);}},failure->{if(!retired&&currentSession()){notificationMessage.setText(UserFeedback.description(failure));UserFeedback.error(root,UserFeedback.description(failure));}});
    }
    private void notifyOperation(String type,String text){notificationWork(()->{notificationService.add(type,text);return notificationService.list();},"Notificação registrada.");}
    @FXML private void refreshAction() { loadDevice(); }

    private void loadDevice() {
        Long id = selected == null ? null : selected.id();
        runManaged(false, BiometricDeviceManager.MAINTENANCE, "Conferindo digitais…", () -> new Snapshot(manager.inspect(),
                id == null ? List.of() : service.listChecked(id)), snapshot -> {
            showInventory(snapshot.inventory()); table.getItems().setAll(snapshot.rows());updateButtons();
            message.setText("Conferência concluída. Ausência no leitor não apaga o vínculo local.");
        },false);
    }

    @FXML private void enrollAction() {
        if (selected == null){showError(new IllegalArgumentException("Selecione um aluno salvo para cadastrar sua digital."));return;}
        String label = selectedFinger();
        if (label == null) return;
        long id = selected.id(); String name = selected.fullName();
        if (!confirm("Cadastrar digital", "Cadastrar uma nova digital para " + name + " (" + label + ")?\n"
                + "No cadastro gerenciado são quatro capturas do mesmo dedo: três para compor o registro e a quarta para validar.\n"
                + "Retire completamente o dedo entre as capturas e apresente-o apenas quando solicitado.\nA comparação de duplicidades é obrigatória antes de salvar.")) return;
        long sequence=++enrollmentSequence;
        var flow=new EnrollmentSession(progress->javafx.application.Platform.runLater(()->{
            if(!retired && currentSession() && sequence==enrollmentSequence && enrollmentSession!=null && enrollmentDialog!=null)enrollmentDialog.render(progress);
        }));
        enrollmentSession=flow;
        enrollmentDialog=new EnrollmentDialogController(this::continueEnrollment,this::restartEnrollment,this::cancelAction);
        enrollmentDialog.show(root.getScene().getWindow(),name,label);
        runManaged(true, BiometricDeviceManager.ENROLLMENT,
                "Aguardando liberação do leitor biométrico. Não coloque o dedo no sensor até que seja solicitado.",
                () -> service.enroll(id, label,flow), a -> {
            enrollmentDialog.completed();
            message.setText("Digital cadastrada e associada. ID no leitor: " + a.templateId()); refreshAfterChange();

        });
    }

    private void continueEnrollment(){if(enrollmentSession!=null)enrollmentSession.proceed();}
    private void restartEnrollment(){if(enrollmentSession!=null)enrollmentSession.restart();}

    private void linkAction(StudentBiometricService.DeviceTemplate row) {
        if (selected == null || row == null || row.association() != null) return;
        String label = selectedFinger();
        if (label == null) return;
        long id = selected.id(); String name = selected.fullName();
        if (!confirm("Vincular digital existente", "Confirma que o ID " + row.templateId() + " do leitor " + row.serial() + " pertence a "
                + name + " (" + label + ")? Apresente o dedo do titular quando solicitado: haverá uma captura para confirmar a correspondência com o ID. Nenhum template será alterado.")) return;
        runManaged(true, BiometricDeviceManager.MAINTENANCE, "Conferindo duplicidades. Depois apresente o dedo do titular para comprovar o ID selecionado.",
                () -> service.linkExisting(id, row.serial(), row.templateId(), label, true), a -> {
            message.setText("ID existente vinculado ao aluno. Digital do equipamento preservada."); refreshAfterChange();
            feedback(Alert.AlertType.INFORMATION, "Digital vinculada com sucesso",
                    label + " associado a " + name + ". A digital foi preservada no leitor.", null);
        });
    }

    private void detailsAction(StudentBiometricService.Listed row){
        String id=row.association().id();
        run(false,"Conferindo integridade local…",()->service.details(id,false),details->{
            String text=details.text();
            var compare=new ButtonType("Conferir conteúdo no leitor",ButtonBar.ButtonData.OTHER);
            var recover=new ButtonType("Recuperar ID ausente",ButtonBar.ButtonData.YES);
            var importContent=new ButtonType("Importar conteúdo do leitor",ButtonBar.ButtonData.OTHER);
            var dialog=new AppDialog(Alert.AlertType.INFORMATION,text,ButtonType.CLOSE,compare);
            if(row.presence()==StudentBiometricService.Presence.MISSING)dialog.getDialogPane().getButtonTypes().add(recover);
            if(details.canImport()&&row.presence()==StudentBiometricService.Presence.PRESENT)dialog.getDialogPane().getButtonTypes().add(importContent);
            dialog.setHeaderText("Detalhes da digital • ID "+row.association().templateId());dialog.initOwner(root.getScene().getWindow());
            dialog.setOnHidden(e->{
                if(dialog.getResult()==compare)runManaged(false,BiometricDeviceManager.DIAGNOSTIC,"Conferindo conteúdo local e remoto…",()->service.details(id,true),value->feedback(Alert.AlertType.INFORMATION,"Conferência da digital",value.text(),null));
                else if(dialog.getResult()==importContent&&confirm("Importar conteúdo com prova de titularidade",text+"\nO banco não possui este template. Apresente o dedo do titular para conferir o ID. Nenhum template do equipamento será alterado ou excluído."))runManaged(true,BiometricDeviceManager.MAINTENANCE,"Conferindo duplicidades; apresente o dedo do titular…",()->{service.importLocalContent(id,true);return true;},ok->{message.setText("Conteúdo importado, criptografado e autenticado. Equipamento preservado.");loadLocal();});
                else if(dialog.getResult()==recover&&confirm("Recuperar digital ausente",text+"\nReinserir somente este ID, sem sobrescrever ou excluir outros templates?"))runManaged(false,BiometricDeviceManager.MAINTENANCE,"Conferindo duplicidades e recuperando…",()->{service.recoverMissing(id,true);return true;},ok->{message.setText("Template reinserido e conferido. Valide o reconhecimento físico com o titular.");refreshAfterChange();});
            });dialog.show();
        });
    }

    private void unlinkAction(StudentBiometricService.Listed row) {
        if(row==null||selected==null||row.association().studentId()!=selected.id())return;
        String owner=selected.fullName(),digit=row.association().fingerLabel();
        if (row == null || !confirm("Desvincular digital", "Remover apenas o vínculo local do ID "
                + row.association().templateId() + " de "+selected.fullName()+" ("+row.association().fingerLabel()+")? \nA digital permanecerá no leitor e poderá ser reconhecida sem aluno associado.")) return;
        run(false, "Desvinculando…", () -> { service.unlink(row.association().id(), true); return true; }, ignored -> {
            message.setText("Associação local removida; digital preservada no leitor."); refreshAfterChange();
            feedback(Alert.AlertType.INFORMATION, "Vínculo removido com sucesso",
                    owner+" • "+digit+". A associação local foi removida. A digital permanece no leitor.", null);
        });
    }

    private void deleteAction(StudentBiometricService.DeviceTemplate row) {
        if (row == null) return;
        String owner = row.student() == null ? "Sem vínculo local" : "Aluno: " + row.student().fullName();
        if (!confirm("Excluir digital do aparelho", "Excluir PERMANENTEMENTE a digital de ID " + row.templateId()
                + " do leitor " + row.serial() + "?\n" + owner
                + "\nDedo: "+(row.association()==null?"Não informado":row.association().fingerLabel())+ "\nA digital será apagada do aparelho e o vínculo local, se existir, será removido. "
                + "Essa ação não pode ser desfeita; será necessário cadastrar a digital novamente.")) return;
        String associationId = row.association() == null ? null : row.association().id();
        runManaged(false, BiometricDeviceManager.MAINTENANCE, "Excluindo a digital selecionada.", () -> {
            service.deleteFromDevice(row.serial(), row.templateId(), associationId, true); return true;
        }, ignored -> {
            message.setText("Digital excluída do aparelho. ID: " + row.templateId()); refreshAfterChange();
            feedback(Alert.AlertType.INFORMATION, "Digital excluída com sucesso",
                    owner+" • "+(row.association()==null?"Dedo não informado":row.association().fingerLabel())+". A digital de ID " + row.templateId() + " foi removida do aparelho e seu vínculo local foi removido.", null);
        });
    }

    @FXML private void cancelAction() {
        // Abandons only the request to use the reader. An in-flight native capture is left alone;
        // service.cancelCapture() reaches the management screen's own capture when one exists.
        prepareCanceled = true;
        manager.cancelRequest();
        requestCancel();
        message.setText("Cancelamento solicitado. A captura em andamento, se houver, não foi interrompida.");
    }
    private record Snapshot(StudentBiometricService.Inventory inventory, List<StudentBiometricService.Listed> rows) { }

    public void selectStudent(Student student) {
        if(busy && (selected==null || student==null || !selected.id().equals(student.id())))return;
        if (selected == null || student == null || !selected.id().equals(student.id()))
            finger.getSelectionModel().clearSelection();
        localQuerySequence++;
        selected = student; table.getItems().clear(); result.setText(""); updateButtons();
        if (student == null) message.setText("Selecione um aluno na lista acima ou salve um novo cadastro para vincular uma digital.");
        if (student != null && !busy) {
            message.setText("Consultando associações locais…");
            loadLocal();
        }
    }

    private void loadLocal() {
        if (selected == null || busy || retired) return;
        long id = selected.id();
        long query = ++localQuerySequence;
        // Local reads do not lock student editing. Ignore stale results after selection changes or hardware actions.
        Task<List<StudentBiometricService.Listed>> task = new Task<>() {
            @Override protected List<StudentBiometricService.Listed> call() { return service.list(id); }
        };
        task.setOnSucceeded(e -> {
            if (retired || busy || query != localQuerySequence || !currentSession()) return;
            table.getItems().setAll(task.getValue());updateButtons();
            if (message.getText().startsWith("Consultando"))
                message.setText(task.getValue().size() + " associação(ões) local(is). Use Conferir leitor e vínculos para verificar o equipamento.");
        });
        task.setOnFailed(e -> {
            if (!retired && query == localQuerySequence && currentSession()) showError(task.getException());
        });
        start(task, "student-biometric-list");
    }

    private void refreshAfterChange() {
        deviceTable.getItems().clear();
        runManaged(false, BiometricDeviceManager.MAINTENANCE, message.getText(), manager::inspect,
                inventory -> { showInventory(inventory); loadLocal(); },false);
    }

    private void showInventory(StudentBiometricService.Inventory inventory) {
        var device = inventory.device();inventoryAt=java.time.Instant.now();communicationFailed=false;
        readerInfo.setText("Fabricante não informado • Modelo "+device.model()+" • Firmware "+device.firmware()+" • Identificação "+device.serialNumber());
        inventoryStamp.setText("Última conferência: "+java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(java.time.ZoneId.systemDefault()).format(inventoryAt)+". Inventário global do leitor "+device.serialNumber()+".");
        deviceTable.getItems().setAll(inventory.templates());
        devicePlaceholder.setText("Nenhuma digital cadastrada no aparelho.");
        updateButtons();
    }

    private void showDeviceState() {
        if (retired) return;
        var current=manager.snapshot();var state=current.state();
        status.getStyleClass().removeAll("reader-connected","reader-disconnected","reader-reconnecting","reader-occupied");
        boolean disconnected=communicationFailed || !service.enabled() || state==BiometricAttendanceMonitor.State.DISCONNECTED || state==BiometricAttendanceMonitor.State.ERROR || current.serial()==null;
        boolean reconnecting=state==BiometricAttendanceMonitor.State.STARTING || state==BiometricAttendanceMonitor.State.RESUMING;
        boolean occupied=state==BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE || state==BiometricAttendanceMonitor.State.EXCLUSIVE_OPERATION;
        status.getStyleClass().add(occupied?"reader-occupied":reconnecting?"reader-reconnecting":disconnected?"reader-disconnected":"reader-connected");
        status.setText(!service.enabled()?"Leitor indisponível. Os vínculos locais continuam consultáveis.":(occupied?"Temporariamente ocupado — ":reconnecting?"Reconectando — ":disconnected?"Desconectado / não conferido — ":"Conectado — ")+stateText(state));
        if(current.serial()!=null)readerInfo.setText(deviceLine(current)+(disconnected?" • Últimas informações conhecidas; conexão atual não confirmada.":""));
        if(inventoryAt!=null && disconnected && !inventoryStamp.getText().contains("não confirmado"))inventoryStamp.setText(inventoryStamp.getText()+" Estado atual não confirmado; dados da última conferência.");
        boolean unavailable=disconnected||reconnecting||occupied;
        enroll.setDisable(busy||unavailable||selected==null||!selected.active());deviceTable.setDisable(busy||unavailable);
    }

    private static String deviceLine(BiometricDeviceManager.DeviceSnapshot device) {
        return "Fabricante não informado • Modelo "+device.model() + " • firmware " + device.firmware() + " • leitor " + device.serial()
                + " • " + stateText(device.state());
    }

    private static String stateText(BiometricAttendanceMonitor.State state) {
        return switch (state) {
            case WAITING -> "Leitor disponível para identificação";
            case STARTING, RESUMING -> "Conectando ao leitor…";
            case PREPARING_EXCLUSIVE, EXCLUSIVE_OPERATION -> "Leitor reservado para operação biométrica";
            case PAUSED, PAUSING -> "Monitoramento pausado";
            case STOPPING -> "Encerrando o monitoramento…";
            case STOPPED -> "Monitor parado";
            case DISCONNECTED -> "Desconectado — tentando reconectar";
            case REVOKED -> "Monitoramento encerrado — entre novamente";
            case ERROR -> "Falha de comunicação com o leitor";
        };
    }

    private void updateButtons() {
        boolean enabled = service.enabled();
        selection.setText(selected == null
                ? "Nenhum aluno selecionado. Selecione um aluno para acessar seus dados e realizar operações biométricas."
                : selected.fullName()+" • "+(selected.active()?"Ativo":"Inativo — ative o cadastro antes de cadastrar digitais")+" • "+table.getItems().size()+" digital(is) vinculada(s)");
        associationPlaceholder.setText(selected == null ? "Selecione um aluno para consultar suas digitais." : "Nenhuma digital vinculada a este aluno. Cadastre uma digital ou vincule um ID existente.");
        refresh.setDisable(busy || !enabled);
        enroll.setDisable(busy || !enabled || selected == null || !selected.active());
        var deviceRow = deviceTable.getSelectionModel().getSelectedItem();

        finger.setDisable(busy || selected == null || !selected.active());
        deviceTable.setDisable(busy); table.setDisable(busy);

    }

    private boolean currentSession() {
        try { return session.generation() == sessionAtCreation && authorization.can(Permission.MANAGE_BIOMETRICS); }
        catch (IllegalStateException e) { return false; }
    }

    private <T> void runManaged(boolean capture, String purpose, String notice, Callable<T> work, Consumer<T> success) {runManaged(capture,purpose,notice,work,success,true);}
    private <T> void runManaged(boolean capture,String purpose,String notice,Callable<T> work,Consumer<T> success,boolean recordOutcome){
        if (busy || retired) return;
        prepareCanceled = false;
        run(capture, notice, () -> manager.exclusive(purpose, work, () -> prepareCanceled), success,recordOutcome);
    }

    private <T> void run(boolean capture, String notice, Callable<T> work, Consumer<T> success){run(capture,notice,work,success,true);}
    private <T> void run(boolean capture,String notice,Callable<T> work,Consumer<T> success,boolean recordOutcome){
        if (busy || retired) return;
        busy = true;
        if (lockStudentControls != null) lockStudentControls.accept(true);
        updateButtons(); message.setText(notice);
        Task<T> task = new Task<>() { @Override protected T call() throws Exception { return work.call(); } };
        task.setOnSucceeded(e -> {
            finish();
            if (!retired && currentSession()){success.accept(task.getValue());if(recordOutcome)notifyOperation("Operação concluída",message.getText());}
        });
        task.setOnFailed(e -> {
            boolean enrollmentFailed=enrollmentSession!=null;
            finish();
            if(enrollmentFailed && enrollmentDialog!=null)enrollmentDialog.failed(friendlyError(task.getException()));
            if (!retired && currentSession()) {
                Throwable failure = task.getException();
                for(Throwable reason=failure;reason!=null;reason=reason.getCause()){
                    if(reason instanceof BiometricException bio && bio.reason()==BiometricException.Reason.COMMUNICATION)communicationFailed=true;
                    if(reason instanceof StudentBiometricService.EnrollmentFailure ef && java.util.Set.of("ERROR_COMM_USB","ERROR_NO_DEVICE","ERROR_IO_ON_HOST").contains(ef.detailCode()))communicationFailed=true;
                }
                if (canceled(failure)) {
                    message.setText("Captura cancelada. "+friendlyError(failure));
                    if(recordOutcome)notifyOperation("Cancelamento",errorMessage(failure));return;
                }
                if (failure instanceof StudentBiometricService.DeletionFailure) deviceTable.getItems().clear();
                updateButtons();
                showDeviceState();
                if(!enrollmentFailed)showError(failure);else message.setText(errorMessage(failure));if(recordOutcome)notifyOperation("Falha na operação",errorMessage(failure));
            }
        });
        start(task, "student-biometric-operation");
    }

    private void finish() {
        enrollmentSequence++;enrollmentSession=null;
        busy = false; prepareCanceled = false;
        if (lockStudentControls != null) lockStudentControls.accept(false);
        updateButtons(); showDeviceState();
    }

    private void requestCancel() {
        Task<Void> task = new Task<>() { @Override protected Void call() { service.cancelCapture(); return null; } };
        task.setOnSucceeded(e -> { if (!retired && busy) message.setText("Cancelamento solicitado. Aguarde o retorno do leitor."); });
        task.setOnFailed(e -> { if (!retired && busy && currentSession()) { showError(task.getException()); } });
        start(task, "student-biometric-cancel");
    }

    private boolean confirm(String title, String text) {
        br.com.wadahouse.view.AppDialog alert= new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION, text, ButtonType.CANCEL, ButtonType.OK);
        alert.setTitle(title); alert.setHeaderText(title);
        if (root.getScene() != null) alert.initOwner(root.getScene().getWindow());
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private String selectedFinger() {
        String value = finger.getValue();
        if (value == null) showError(new IllegalArgumentException("Selecione o dedo que será cadastrado ou vinculado."));
        return value;
    }

    private void showError(Throwable failure) {
        message.setText(errorMessage(failure));
        feedback(Alert.AlertType.ERROR, "Operação biométrica não concluída", friendlyError(failure), errorMessage(failure));
    }

    private void feedback(Alert.AlertType type, String title, String text, String details) {
        if (retired || !currentSession() || root.getScene() == null || root.getScene().getWindow() == null) return;
        br.com.wadahouse.view.AppDialog alert= new br.com.wadahouse.view.AppDialog(type, text, ButtonType.OK);
        alert.setTitle(title); alert.setHeaderText(title);
        alert.initOwner(root.getScene().getWindow());
        alert.initModality(javafx.stage.Modality.WINDOW_MODAL);
        alert.getDialogPane().setId("real-biometric-feedback");
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        if (details != null) {
            TextArea diagnostic = FxmlViews.load("/fxml/components/diagnostic-details.fxml",null);
            diagnostic.setText(details);
            alert.getDialogPane().setExpandableContent(diagnostic);
        }
        // Owner-modal without nesting the JavaFX event loop in asynchronous task callbacks.
        alert.show();
    }

    private static void start(Task<?> task, String name) { var thread = new Thread(task, name); thread.setDaemon(true); thread.start(); }
    private static boolean canceled(Throwable failure){
        return failure instanceof BiometricDeviceManager.OperationCanceled
                || failure instanceof BiometricException bio && bio.reason()==BiometricException.Reason.CANCELED
                || failure instanceof StudentBiometricService.EnrollmentFailure ef && java.util.Set.of("ERROR_CAPTURE_CANCELED","CANCEL_REQUESTED").contains(ef.detailCode());
    }

    private static String errorMessage(Throwable failure) {
        if (failure instanceof StudentBiometricService.EnrollmentFailure enrollment)
            return failureDescription(enrollment.detailCode()) + " Associação não criada. Confira o ID "
                    + enrollment.templateId() + " no leitor " + enrollment.deviceSerial()
                    + " antes de repetir. Referência da operação: " + enrollment.operationId()
                    + " (" + enrollment.detailCode() + ").";
        if (failure instanceof BiometricException bio) return switch (bio.reason()) {
            case CANCELED -> "Captura cancelada.";
            case TIMEOUT -> "Tempo de captura esgotado. Confira o leitor antes de tentar novamente.";
            case COMMUNICATION -> "Comunicação com o leitor interrompida. Confira o USB e a porta configurada.";
            case BUSY -> "Leitor ocupado. Aguarde a operação atual.";
            case UNAVAILABLE -> "Função indisponível neste equipamento/firmware.";
            case NATIVE_LIBRARY -> "Não foi possível carregar o SDK nativo. Confira Java x64 e as bibliotecas do fabricante.";
            default -> "Operação biométrica não concluída: " + bio.sdkCode();
        };
        if (failure instanceof IllegalArgumentException || failure instanceof IllegalStateException || failure instanceof SecurityException)
            return failure.getMessage();
        return "Não foi possível concluir a operação. Confira as associações e pendências antes de repetir.";
    }

    private static String friendlyError(Throwable failure) {
        if(failure instanceof BiometricException bio && bio.reason()==BiometricException.Reason.UNAVAILABLE)
            return "Esta função não está disponível no leitor conectado. Para cadastrar, selecione explicitamente Cadastro convencional em Configurações da Academia → Leitor biométrico e salve.";
        if (failure instanceof StudentBiometricService.DeletionFailure)
            return "Não foi possível confirmar toda a exclusão. A digital pode ter sido removida do aparelho. "
                    + "Use Conferir leitor e vínculos e confira o ID antes de tentar outra operação. Os detalhes contêm a referência para conferência.";
        if (failure instanceof StudentBiometricService.EnrollmentFailure enrollment)
            return failureDescription(enrollment.detailCode())
                    + " O vínculo com o aluno não foi criado. Use Conferir leitor e vínculos antes de tentar novamente.";
        if (failure instanceof BiometricException bio) return switch (bio.reason()) {
            case CAPTURE -> failureDescription(bio.sdkCode());
            case CANCELED -> "Captura cancelada. Aguarde a liberação segura do leitor antes de iniciar outra operação.";
            case TIMEOUT -> "O tempo de espera terminou. Prepare o dedo e tente novamente após conferir o leitor.";
            case COMMUNICATION -> "A comunicação com o leitor foi interrompida. Confira o cabo USB; a conexão é automática.";
            case BUSY -> "O leitor está ocupado. Aguarde a operação atual terminar.";
            case UNAVAILABLE -> "Esta função não está disponível no leitor conectado.";
            case NATIVE_LIBRARY -> "Não foi possível carregar o componente do leitor. Confira a instalação do SDK e o Java de 64 bits.";
            case ID_OCCUPIED -> "Essa digital ou esse ID já está cadastrado no leitor. Confira os vínculos antes de continuar.";
            case INVALID_ID -> "O identificador informado não é válido. Use um número positivo.";
            case NOT_INITIALIZED, CLOSED -> "O leitor não está conectado. A conexão é automática; aguarde e tente novamente.";
            default -> "O leitor não conseguiu concluir a operação. Confira a conexão e os vínculos antes de tentar novamente.";
        };
        if (failure instanceof IllegalArgumentException || failure instanceof IllegalStateException || failure instanceof SecurityException)
            return failure.getMessage();
        return "Não foi possível concluir a operação. Confira o leitor e os vínculos antes de tentar novamente.";
    }

    private static String failureDescription(String code) {
        if (code == null || code.isBlank()) return "A operação foi interrompida antes de registrar um resultado.";
        return switch (code) {
            case "TEMPLATE_HASH_MISMATCH" -> "O conteúdo conferido no leitor divergiu do composto protegido no sistema. Preserve a pendência para reconciliação.";
            case "SAVED_TEMPLATE_NOT_MATCHING" -> "A conferência biométrica após a gravação não foi confirmada. Preserve o ID e confira a pendência antes de repetir.";
            case "ERROR_MERGING" -> "O leitor não conseguiu combinar as três amostras da digital. Use o MESMO DEDO nas três capturas, "
                    + "retirando e reapresentando entre as leituras, com a parte central bem apoiada e posição semelhante. "
                    + "Siga os sinais do leitor e aguarde o resultado na tela.";
            case "ERROR_CAPTURE", "ERROR_NO_FINGER_DETECTED" -> "O leitor não conseguiu capturar a digital. Confira o posicionamento do dedo e siga os sinais do leitor.";
            case "ERROR_TEMPLATE_ALREADY_ENROLLED" -> "Essa digital já está cadastrada no leitor. Use Identificar aluno para descobrir seu ID e vincule o ID existente.";
            case "ERROR_CAPTURE_TIMEOUT" -> "O tempo para capturar a digital terminou.";
            case "ERROR_CAPTURE_CANCELED", "CANCEL_REQUESTED" -> "A captura foi cancelada.";
            case "ERROR_COMM_USB", "ERROR_NO_DEVICE", "ERROR_IO_ON_HOST" -> "Houve uma falha de comunicação com o leitor.";
            case "APPLICATION_OR_DATABASE_FAILURE" -> "O cadastro não foi concluído no sistema; houve uma falha de gravação ou alteração da sessão/situação do aluno.";
            default -> "O leitor não conseguiu concluir o cadastro. Confira a conexão e os vínculos antes de tentar novamente.";
        };
    }
}
