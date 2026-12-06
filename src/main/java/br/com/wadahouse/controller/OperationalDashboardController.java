package br.com.wadahouse.controller;

import br.com.wadahouse.repository.AttendanceAutomationRepository.Notice;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.OperationalDashboardService.PendingRow;
import br.com.wadahouse.view.*;
import java.util.function.LongConsumer;
import javafx.animation.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

public final class OperationalDashboardController {
    private final OperationalDashboardService service;
    private final LongConsumer open;
    private final Runnable showTerminal,showMonitor;
    private final long generation;
    private boolean retired,busy,saving,promptOpen;
    private Timeline updates;
    private Runnable unavailable=()->{};
    public void setUnavailableListener(Runnable listener){unavailable=listener;}
    private java.util.function.Consumer<OperationalDashboardService.Data> summaryListener=d->{};
    public void setSummaryListener(java.util.function.Consumer<OperationalDashboardService.Data> listener){summaryListener=listener;}
    @FXML private VBox root,assignment;
    @FXML private Label state,message;
    @FXML private Button terminal,monitor,openLesson,resolve;
    @FXML private ListView<Notice> notices;
    @FXML private ComboBox<PendingRow> pending;
    @FXML private ComboBox<ClassAttendanceService.MonitorLesson> candidates;
    @FXML private TextArea reason;
    public OperationalDashboardController(OperationalDashboardService service,LongConsumer open,Runnable terminal,Runnable monitor){this.service=service;generation=service.sessionStamp();this.open=open;showTerminal=terminal;showMonitor=monitor;}
    @FXML private void initialize(){
        notices.setCellFactory(list->new ListCell<>(){protected void updateItem(Notice n,boolean empty){super.updateItem(n,empty);setText(empty||n==null?null:n.message());setWrapText(true);prefWidthProperty().bind(list.widthProperty().subtract(30));setMaxWidth(Double.MAX_VALUE);}});
        pending.valueProperty().addListener((o,a,b)->{candidates.getItems().setAll(b==null?java.util.List.of():b.candidates());candidates.getSelectionModel().clearSelection();});
        root.sceneProperty().addListener((o,a,b)->{if(a!=null&&b==null){retired=true;updates.stop();}});
        updates=new Timeline(new KeyFrame(Duration.seconds(5),e->{if(reason.getText().isBlank())refresh();}));updates.setCycleCount(Animation.INDEFINITE);updates.play();refresh();
    }
    @FXML private void refresh(){
        if(retired||busy||!service.isCurrent(generation))return;busy=true;
        AsyncAction.run(root,message,service::load,d->{
            busy=false;if(retired||!service.isCurrent(generation))return;state.setText(d.state());notices.getItems().setAll(d.notices());
            var selected=pending.getValue();var chosen=candidates.getValue();pending.getItems().setAll(d.pending());
            if(selected!=null)d.pending().stream().filter(p->p.id()==selected.id()).findFirst().ifPresent(pending::setValue);
            if(chosen!=null)candidates.getItems().stream().filter(c->c.session().id()==chosen.session().id()).findFirst().ifPresent(candidates::setValue);
            summaryListener.accept(d);
            visible(assignment,d.canMonitor()&&!d.pending().isEmpty());visible(terminal,d.canMonitor());visible(monitor,d.canMonitor());
            message.setText(d.pending().size()+" identificação(ões) aguardando atribuição.");
        },failure->{busy=false;if(!retired&&service.isCurrent(generation)){unavailable.run();state.setText("Estado do leitor indisponível. Atualize para conferir.");message.setText(UserFeedback.description(failure));}});
    }
    @FXML private void openLesson(){var n=notices.getSelectionModel().getSelectedItem();if(n==null||n.sessionId()==null){message.setText("Selecione uma notificação de aula para conferir. Para identificações pendentes, use a atribuição abaixo.");return;}open.accept(n.sessionId());}
    @FXML private void openTerminal(){showTerminal.run();}
    @FXML private void openMonitor(){showMonitor.run();}
    @FXML private void resolve(){resolve(null);}
    private void resolve(Runnable after){
        var p=pending.getValue();var c=candidates.getValue();String text=reason.getText();
        if(p==null||c==null){message.setText("Escolha a identificação e uma aula candidata.");return;}
        if(text.isBlank()){message.setText("Informe a justificativa da atribuição.");reason.requestFocus();return;}
        if(busy)return;busy=true;saving=true;
        AsyncAction.run(root,message,()->{service.resolve(generation,p.id(),c.session().id(),text);return true;},v->{busy=false;saving=false;if(retired||!service.isCurrent(generation))return;reason.clear();if(after==null)refresh();else after.run();},failure->{busy=false;saving=false;if(!retired&&service.isCurrent(generation))UserFeedback.error(root,UserFeedback.description(failure));});
    }
    public void requestLeave(String destination,Runnable after){
        if(saving){message.setText("Aguarde o salvamento da atribuição antes de sair.");return;}
        if(reason.getText().isBlank()){after.run();return;}
        if(promptOpen)return;promptOpen=true;
        var save=new ButtonType("Salvar e continuar",ButtonBar.ButtonData.YES);var discard=new ButtonType("Descartar",ButtonBar.ButtonData.NO);var stay=new ButtonType("Continuar editando",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=new br.com.wadahouse.view.AppDialog(Alert.AlertType.CONFIRMATION,"Há uma atribuição de presença ainda não salva. Destino: "+destination+".",save,discard,stay);
        dialog.setTitle("Atribuição não salva");dialog.setHeaderText("Identificação pendente");dialog.initOwner(root.getScene().getWindow());
        dialog.setOnHidden(e->{promptOpen=false;if(dialog.getResult()==discard)after.run();else if(dialog.getResult()==save)resolve(after);});dialog.show();
    }
    private void visible(javafx.scene.Node n,boolean v){n.setVisible(v);n.setManaged(v);}
}
