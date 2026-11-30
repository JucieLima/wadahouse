package br.com.wadahouse.controller;

import br.com.wadahouse.service.*;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.util.Duration;
import java.util.ArrayDeque;
import java.util.function.Consumer;

/** Presentation only. A FIFO preserves capture order while each response is visible. */
public final class StudentTerminalController {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(StudentTerminalController.class);
    private final BiometricAttendanceMonitor monitor;
    private final ArrayDeque<BiometricAttendanceMonitor.Snapshot> queue=new ArrayDeque<>();
    private final Consumer<BiometricAttendanceMonitor.Snapshot> observer=s->Platform.runLater(()->accept(s));
    private PauseTransition reset;
    private boolean disposed,showing;
    private String lastResponse;
    @FXML private Label title,message,lesson,reader;
    public StudentTerminalController(BiometricAttendanceMonitor monitor){this.monitor=monitor;}
    @FXML private void initialize(){
        reset=new PauseTransition(Duration.seconds(5));reset.setOnFinished(e->{showing=false;next();});
        monitor.subscribe(observer);waiting();
    }
    private void accept(BiometricAttendanceMonitor.Snapshot s){
        if(disposed)return;
        reader.setText(stateText(s));
        if(s.result()!=null || s.message().startsWith("Digital não reconhecida")){
            log.debug("Terminal recebeu resposta: estado={} resultado={} aluno={}",s.state(),
                    s.result()==null?"desconhecida":s.result().status(),s.result()==null||s.result().student()==null?"-":s.result().student().id());
            var result=s.result();String signature=result==null?s.message():result.status()+":"+(result.student()==null?"":result.student().id())+":"+(result.lesson()==null?"":result.lesson().session().id());
            if(signature.equals(lastResponse))return;lastResponse=signature;
            queue.add(s);if(!showing)next();
        }else if(s.state()==BiometricAttendanceMonitor.State.PREPARING_EXCLUSIVE
                || s.state()==BiometricAttendanceMonitor.State.EXCLUSIVE_OPERATION){
            queue.clear();reset.stop();showing=false;lastResponse=null;
            title.setText("Apresente sua digital");lesson.setText("");
            message.setText("Leitor temporariamente ocupado. Aguarde a conclusão do cadastro.");
        }else if(s.state()!=BiometricAttendanceMonitor.State.WAITING && s.state()!=BiometricAttendanceMonitor.State.STARTING){
            queue.clear();reset.stop();showing=false;lastResponse=null;waiting();
        }else if(!showing)waiting();
    }
    private void next(){
        if(disposed)return;
        var s=queue.poll();if(s==null){lastResponse=null;waiting();return;}
        showing=true;var r=s.result();
        br.com.wadahouse.view.FeedbackTone.apply(title,r==null?"error":br.com.wadahouse.view.FeedbackTone.of(r.status()));
        br.com.wadahouse.view.FeedbackTone.apply(message,r==null?"error":br.com.wadahouse.view.FeedbackTone.of(r.status()));
        title.setText(r==null?"Digital não reconhecida":r.status()==ClassAttendanceService.BiometricStatus.UNASSOCIATED?"Digital reconhecida — cadastro a verificar":r.student()==null?"Identificação recebida":r.student().fullName());
        lesson.setText(r!=null && r.lesson()!=null?r.lesson().className()+" — "+r.lesson().session().start()+" às "+r.lesson().session().end():"");
        if(r==null)message.setText("Reposicione o dedo e tente novamente.");
        else if(r.status()==ClassAttendanceService.BiometricStatus.RECORDED){title.setText("Bem-vindo, "+r.student().fullName()+"!");message.setText("Presença registrada com sucesso. Tenha um excelente treino!");}
        else message.setText(r.message());
        reset.playFromStart();
    }
    private void waiting(){
        br.com.wadahouse.view.FeedbackTone.apply(title,"info");br.com.wadahouse.view.FeedbackTone.apply(message,"info");
        var s=monitor.snapshot();title.setText("Apresente sua digital");lesson.setText("");
        message.setText(!monitor.enabled()?"Biometria desabilitada nesta instalação. Registre a presença com o professor."
                :s.state()==BiometricAttendanceMonitor.State.WAITING?"Aguarde a identificação para confirmar sua presença."
                :"Leitor indisponível. Procure o professor para registrar a presença manualmente.");
        reader.setText(stateText(s));
    }
    private String stateText(BiometricAttendanceMonitor.Snapshot s){
        if(!monitor.enabled())return "Monitoramento desabilitado na configuração";
        return switch(s.state()){
        case WAITING->"Leitor ativo — aguardando digital";
        case STARTING, RESUMING->"Conectando ao leitor…";
        case PREPARING_EXCLUSIVE, EXCLUSIVE_OPERATION->"Leitor temporariamente ocupado. Aguarde a conclusão do cadastro.";
        case DISCONNECTED->"Leitor desconectado ou com falha de comunicação — tentando reconectar";
        case ERROR->"Erro no registro da frequência. Procure o professor; presença não confirmada.";
        case PAUSED,PAUSING->"Monitoramento pausado";
        case STOPPED->"Reconectando ao leitor…";
        case STOPPING->"Encerrando o monitoramento…";
        case REVOKED->"Monitoramento encerrado — entre novamente no sistema";
    };}
    public void dispose(){disposed=true;reset.stop();queue.clear();monitor.unsubscribe(observer);}
}
