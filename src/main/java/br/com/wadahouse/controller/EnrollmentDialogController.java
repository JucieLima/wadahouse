package br.com.wadahouse.controller;

import br.com.wadahouse.service.biometric.EnrollmentSession;
import br.com.wadahouse.view.FxmlViews;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;

/** Presentation only: the existing enrollment session owns every decision and native operation. */
public final class EnrollmentDialogController {
    @FXML private VBox root,captureIndicators,sample1,sample2,sample3,sample4;
    @FXML private Label studentName,fingerName,intro,step,notice,captureCount,state1,state2,state3,state4,captureComplete;
    @FXML private ProgressBar progress;
    @FXML private org.kordamp.ikonli.javafx.FontIcon completionCheck;
    @FXML private Button continueButton,restartButton,cancelButton,closeButton;
    private final Runnable onContinue,onRestart,onCancel;
    private Stage window;
    private boolean active=true,critical,conventional,managedStarted;
    private int accepted;
    public EnrollmentDialogController(Runnable proceed,Runnable restart,Runnable cancel){onContinue=proceed;onRestart=restart;onCancel=cancel;}
    public void show(Window owner,String name,String finger){
        VBox content=FxmlViews.load("/fxml/biometric-enrollment.fxml",this);
        studentName.setText(name);fingerName.setText("Dedo: "+finger+" • Operação: cadastro de digital");
        window=new Stage();window.initOwner(owner);window.initModality(Modality.WINDOW_MODAL);window.setTitle("Cadastro Biométrico — "+name);
        window.setScene(new Scene(content,760,410));window.setMinWidth(620);window.setResizable(false);
        window.setOnCloseRequest(e->{if(active){e.consume();cancel();}});window.show();window.centerOnScreen();
    }
    public void render(EnrollmentSession.Progress p){
        if(!active)return;
        critical=p.critical();
        if(p.stage()==EnrollmentSession.Stage.CONVENTIONAL)conventional=true;
        else if(p.stage()!=EnrollmentSession.Stage.WAITING && p.stage()!=EnrollmentSession.Stage.FAILED)managedStarted=true;
        if(p.stage()!=EnrollmentSession.Stage.FAILED)accepted=p.accepted();
        boolean managed=managedStarted && !conventional;
        window.setHeight(managed?610:420);
        captureIndicators.setVisible(managed);captureIndicators.setManaged(managed);
        continueButton.setVisible(!conventional);continueButton.setManaged(!conventional);
        restartButton.setVisible(!conventional);restartButton.setManaged(!conventional);
        if(conventional)intro.setText("Cadastro convencional: siga as três leituras indicadas pelo equipamento. Aguarde a confirmação na tela; não há progresso intermediário disponível.");
        updateIndicators();
        step.setText(switch(p.stage()){
            case WAITING->managedStarted?"Cadastro reiniciado — prepare a primeira amostra":"Aguardando liberação do leitor";case CONVENTIONAL->"Cadastro convencional em andamento";
            case PRESENT->"Posicione o dedo sobre o sensor";case CAPTURING->accepted<3?"Capturando amostra "+(accepted+1):"Capturando validação final";
            case ACCEPTED->"Captura aceita";case REJECTED->"Captura não aceita";
            case REMOVE->accepted<3?"Amostra "+(accepted+1)+" — retire o dedo":"Validação final — retire o dedo";
            case MATCHING->"Validando amostras";case MERGING->"Preparando registro biométrico";
            case VALIDATING->"Validação independente";case SAVING->"Gravando e conferindo o cadastro";
            case COMPLETE->"Cadastro confirmado";case FAILED->"Cadastro interrompido";
        });
        String text=p.message();
        if(p.stage()==EnrollmentSession.Stage.ACCEPTED)text="Captura realizada com sucesso. Retire completamente o dedo do leitor antes de continuar.";
        if(p.stage()==EnrollmentSession.Stage.SAVING)text="Gravando e conferindo o cadastro biométrico. Aguarde a conclusão. Esta etapa não pode ser cancelada.";
        if(p.stage()==EnrollmentSession.Stage.PRESENT || p.stage()==EnrollmentSession.Stage.CAPTURING)text="Posicione o dedo sobre o sensor e aguarde o retorno do leitor.";
        if(p.stage()==EnrollmentSession.Stage.REMOVE && accepted==3)text="As três amostras foram capturadas. Realize a última captura para validar o cadastro biométrico. "+text;
        notice.setText(text);
        continueButton.setDisable(!p.decision());restartButton.setDisable(!p.decision()||accepted==0);
        cancelButton.setDisable(critical);
    }
    private void updateIndicators(){
        var boxes=java.util.List.of(sample1,sample2,sample3,sample4);var labels=java.util.List.of(state1,state2,state3,state4);
        for(int i=0;i<4;i++){
            var box=boxes.get(i);box.getStyleClass().removeAll("capture-accepted","capture-current");
            if(i<accepted)box.getStyleClass().add("capture-accepted");else if(i==accepted)box.getStyleClass().add("capture-current");
            labels.get(i).setText(i<accepted?"Aceita":i==accepted?"Etapa atual":"Aguardando");
        }
        progress.setProgress(accepted/4.0);captureCount.setText(accepted+" de 4 capturas validadas — "+accepted*25+"%");
        captureComplete.setVisible(accepted==4&&active);captureComplete.setManaged(captureComplete.isVisible());
    }
    public void completed(){
        completionCheck.setVisible(true);completionCheck.setManaged(true);step.getStyleClass().add("enrollment-confirmed");
        closeButton.getStyleClass().add("primary-button");
        ended("Cadastro concluído","Digital cadastrada e vinculada ao aluno com sucesso.");
    }
    public void failed(String message){ended("Cadastro não concluído",message);}
    private void ended(String title,String message){active=false;critical=false;step.setText(title);notice.setText(message);captureComplete.setVisible(false);captureComplete.setManaged(false);continueButton.setDisable(true);restartButton.setDisable(true);cancelButton.setVisible(false);cancelButton.setManaged(false);closeButton.setVisible(true);closeButton.setManaged(true);closeButton.requestFocus();}
    public void retire(){if(window!=null)window.hide();}
    @FXML private void proceed(){continueButton.setDisable(true);restartButton.setDisable(true);onContinue.run();}
    @FXML private void restart(){continueButton.setDisable(true);restartButton.setDisable(true);onRestart.run();}
    @FXML private void cancel(){if(!active)return;if(critical){notice.setText("A gravação e a conferência estão em andamento. Aguarde a conclusão.");return;}cancelButton.setDisable(true);continueButton.setDisable(true);restartButton.setDisable(true);notice.setText("Cancelamento solicitado. Aguarde a liberação segura do leitor.");onCancel.run();}
    @FXML private void close(){if(active)cancel();else window.close();}
}
