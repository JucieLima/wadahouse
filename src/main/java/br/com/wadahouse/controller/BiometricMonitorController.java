package br.com.wadahouse.controller;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import java.util.concurrent.Callable;
import javafx.animation.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

public final class BiometricMonitorController {
    private final BiometricAttendanceMonitor monitor;
    private final ClassAttendanceService attendance;
    private final SessionService session;
    private final AuthorizationService auth;
    private final Runnable back;
    private final long generation;
    private volatile boolean retired;
    private boolean working;
    private Timeline updates;
    private javafx.concurrent.Task<?> currentAction;
    @FXML private VBox root;
    @FXML private Label state,result,pupil,belt,registration,lesson,occurrence,device,message;
    @FXML private ComboBox<ClassAttendanceService.MonitorLesson> fixedLesson;
    @FXML private CheckBox automatic;
    @FXML private TitledPane configuration;
    @FXML private Button connect,disconnect,refresh,start,pause,resume,stop;

    public BiometricMonitorController(BiometricAttendanceMonitor monitor,ClassAttendanceService attendance,
            SessionService session,AuthorizationService auth,Runnable back) {
        this.monitor=monitor;this.attendance=attendance;this.session=session;this.auth=auth;this.back=back;generation=session.generation();
    }
    @FXML private void initialize() {
        auth.require(Permission.MANAGE_BIOMETRICS);auth.require(Permission.RECORD_ATTENDANCE);
        fixedLesson.disableProperty().bind(automatic.selectedProperty().or(start.disabledProperty()));
        message.visibleProperty().bind(message.textProperty().isNotEmpty());message.managedProperty().bind(message.visibleProperty());
        updates=new Timeline(new KeyFrame(Duration.millis(200),e -> render()));updates.setCycleCount(Animation.INDEFINITE);updates.play();
        root.sceneProperty().addListener((o,old,scene)->{if(old!=null && scene==null)dispose();});
        refresh();
    }
    @FXML private void connect(){monitor.allowAutomatic();run(() -> {monitor.connect();return null;},v -> {});}
    @FXML private void disconnect(){run(() -> {monitor.disconnect();return null;},v -> {});}
    @FXML private void refresh(){run(attendance::monitorLessons,rows -> {
        var chosen=fixedLesson.getValue();fixedLesson.getItems().setAll(rows);
        if(chosen!=null)rows.stream().filter(l -> l.session().id()==chosen.session().id()).findFirst().ifPresent(fixedLesson::setValue);
        message.setText(rows.isEmpty()?"Nenhuma janela de coleta aberta. A coleta começa 15 minutos antes da aula.":"Selecione uma aula fixa ou marque Resolução automática.");
    });}
    @FXML private void start(){
        var chosen=fixedLesson.getValue();
        if(!automatic.isSelected() && chosen==null){message.setText("Selecione uma aula com coleta aberta ou marque Resolução automática.");fixedLesson.requestFocus();return;}
        Long id=automatic.isSelected()?null:chosen.session().id();
        run(() -> {monitor.start(id,() -> session.isCurrent(generation));return null;},v -> configuration.setExpanded(false));
    }
    @FXML private void pause(){run(() -> {monitor.pause();return null;},v -> {});}
    @FXML private void resume(){run(() -> {monitor.resume();return null;},v -> {});}
    @FXML private void stop(){run(() -> {monitor.stop().join();return null;},v -> {});}
    @FXML private void back(){dispose();back.run();}
    public void dispose(){if(retired)return;retired=true;if(updates!=null)updates.stop();if(currentAction!=null)currentAction.cancel(false);}
    private <T>void run(Callable<T> work,java.util.function.Consumer<T> success) {
        if(working || retired)return;working=true;
        currentAction=AsyncAction.run(refresh,message,() -> {if(retired)throw new IllegalStateException("Tela encerrada.");return work.call();},v -> {
            working=false;if(retired || !session.isCurrent(generation))return;success.accept(v);render();
        },failure -> {working=false;if(!retired && session.isCurrent(generation))UserFeedback.error(root,UserFeedback.description(failure));});
    }
    private void render() {
        if(retired)return;
        if(!session.isCurrent(generation)){dispose();result.setText("Sessão encerrada. Entre novamente.");return;}
        var s=monitor.automaticRun()?monitor.snapshot():monitor.snapshot(generation);
        state.setText(switch(s.state()) {
            case STOPPED->"Parado";case STARTING->"Iniciando";case WAITING->"Ativo — aguardando digital";
            case PAUSING->"Pausando";case PAUSED->"Pausado";case STOPPING->"Parando — liberando leitor";
            case DISCONNECTED->"Desconectado";case REVOKED->"Sessão revogada";case ERROR->"Operação interrompida";
            case PREPARING_EXCLUSIVE->"Preparando operação exclusiva";case EXCLUSIVE_OPERATION->"Leitor ocupado por operação biométrica";
            case RESUMING->"Retomando monitoramento";
        });
        result.setText(monitor.enabled()?s.message():"Biometria indisponível na configuração. Habilite a integração real e reinicie a aplicação para conectar o leitor.");
        occurrence.setText("Última ocorrência: "+java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(attendance.academyZone()).format(s.occurredAt()));
        var r=s.result();br.com.wadahouse.view.FeedbackTone.apply(result,r==null?(s.state()==BiometricAttendanceMonitor.State.ERROR?"error":"info"):br.com.wadahouse.view.FeedbackTone.of(r.status()));var student=r==null?null:r.student();
        pupil.setText(student==null?"Aguardando identificação":student.fullName());
        belt.setText(student==null?"Faixa: —":"Faixa: "+(student.belt()==null?"Não informada":student.belt()));
        registration.setText(student==null?"Cadastro: —":"Cadastro: "+(student.active()?"Ativo":"Inativo"));
        lesson.setText(r!=null && r.lesson()!=null?"Aula: "+r.lesson():!automatic.isSelected() && fixedLesson.getValue()!=null?"Aula fixa: "+fixedLesson.getValue():"Aula: aguardando resolução");
        device.setText(s.device()==null?"Leitor desconectado":"Última conexão: "+s.device().model()+" • Firmware "+s.device().firmware()+" • Série "+s.device().serialNumber());
        boolean running=monitor.running();
        boolean revoked=s.state()==BiometricAttendanceMonitor.State.REVOKED;
        configuration.setDisable(working || running || revoked);
        connect.setDisable(working || running || revoked || !monitor.enabled());disconnect.setDisable(working || running || revoked || !monitor.enabled());
        start.setDisable(working || running || revoked || s.state()==BiometricAttendanceMonitor.State.DISCONNECTED || s.device()==null || !monitor.enabled());
        pause.setDisable(working || !running || s.state()!=BiometricAttendanceMonitor.State.WAITING);
        resume.setDisable(working || s.state()!=BiometricAttendanceMonitor.State.PAUSED);stop.setDisable(working || !running);
        automatic.setDisable(working || running || revoked);refresh.setDisable(working || running || revoked);
    }
}
