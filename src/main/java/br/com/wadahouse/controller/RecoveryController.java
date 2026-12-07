package br.com.wadahouse.controller;

import br.com.wadahouse.service.backup.*;
import br.com.wadahouse.view.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;
import java.nio.file.*;

public final class RecoveryController {
    @FXML private VBox root,form;
    @FXML private TextField archive,destination;
    @FXML private PasswordInput password;
    @FXML private Label message,summary;
    @FXML private Button restore;
    private final Path defaultRoot,defaultBackup;private final OfflineRecovery recovery=new OfflineRecovery();
    private OfflineRecovery.Prepared prepared;private boolean busy,disposed;
    public RecoveryController(Path root,Path backup){defaultRoot=root;defaultBackup=backup;}
    @FXML private void initialize(){
        destination.setText(defaultRoot.toString());if(defaultBackup!=null)archive.setText(defaultBackup.toString());
        archive.textProperty().addListener((o,a,b)->invalidate());password.textProperty().addListener((o,a,b)->invalidate());
        restore.setDisable(true);
    }
    private void invalidate(){if(prepared!=null){prepared.close();prepared=null;}restore.setDisable(true);summary.setText("Valide o pacote antes de restaurar. Nenhum banco novo será criado por este assistente.");}
    @FXML private void chooseArchive(){var chooser=new FileChooser();chooser.setTitle("Selecionar backup criptografado");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Backup WadaHouse","*.wbackup"));var file=chooser.showOpenDialog(root.getScene().getWindow());if(file!=null)archive.setText(file.toString());}
    @FXML private void chooseDestination(){var chooser=new DirectoryChooser();chooser.setTitle("Diretório de dados para recuperação");var folder=chooser.showDialog(root.getScene().getWindow());if(folder!=null){destination.setText(folder.toString());}}
    @FXML private void verify(){
        if(busy)return;invalidate();Path file;try{file=Path.of(archive.getText());if(!Files.isRegularFile(file))throw new IllegalArgumentException();}catch(Exception e){message.setText("Selecione um arquivo de backup existente.");return;}
        char[] secret=password.getText().toCharArray();password.setText("");busy=true;
        AsyncAction.run(form,message,()->{try{return recovery.prepare(file,secret);}catch(java.io.IOException e){throw new IllegalArgumentException(e.getMessage(),e);}},value->{busy=false;if(disposed){value.close();return;}prepared=value;var v=value.verified();summary.setText("Pacote autenticado. WadaHouse "+v.version()+" • "+v.created()+"\n"+v.files()+" arquivos • "+v.bytes()+" bytes • "+v.templates()+" templates descriptografados e conferidos.\nNenhum conteúdo do leitor foi alterado.");restore.setDisable(false);},failure->{busy=false;if(!disposed)UserFeedback.error(root,UserFeedback.description(failure));});
    }
    @FXML private void restore(){
        if(busy||prepared==null)return;Path target;try{target=Path.of(destination.getText()).toAbsolutePath().normalize();}catch(Exception e){message.setText("Informe um diretório de dados absoluto.");return;}
        var confirm=new ButtonType("Restaurar ambiente",ButtonBar.ButtonData.YES);var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Destino: "+target+"\nBackup: "+prepared.verified().created()+".\nFeche o WadaHouse e outros diagnósticos. O ambiente anterior será preservado. A operação não sincroniza nem apaga templates no leitor.",confirm,ButtonType.CANCEL);
        dialog.initOwner(root.getScene().getWindow());dialog.setHeaderText("Confirmar recuperação dos dados?");
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=confirm)return;
        busy=true;var selected=prepared;
        AsyncAction.run(form,message,()->{try{return recovery.restore(selected,target,true);}catch(java.io.IOException e){throw new IllegalStateException(e.getMessage(),e);}},previous->{busy=false;invalidate();message.setText("Restauração concluída. Ambiente anterior preservado em "+previous+". Abra o WadaHouse sem elevação e confira os dados antes de qualquer recuperação no leitor.");},failure->{busy=false;UserFeedback.error(root,UserFeedback.description(failure));});
    }
    @FXML private void rollback(){
        if(busy)return;Path target=Path.of(destination.getText()).toAbsolutePath().normalize();
        var confirm=new ButtonType("Reverter recuperação",ButtonBar.ButtonData.YES);var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Destino: "+target+". O assistente recuperará a imagem anterior preservada pelo marcador de recuperação interrompida. Feche o aplicativo e diagnósticos.",confirm,ButtonType.CANCEL);dialog.initOwner(root.getScene().getWindow());dialog.setHeaderText("Reverter recuperação interrompida?");if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=confirm)return;
        busy=true;AsyncAction.run(form,message,()->{try{recovery.rollback(target);return true;}catch(java.io.IOException e){throw new IllegalStateException(e.getMessage(),e);}},ok->{busy=false;message.setText("Ambiente anterior recuperado. Abra o WadaHouse para conferir.");},failure->{busy=false;UserFeedback.error(root,UserFeedback.description(failure));});
    }
    @FXML private void repair(){
        if(busy)return;Path target=Path.of(destination.getText()).toAbsolutePath().normalize();
        var confirm=new ButtonType("Solicitar correção administrativa",ButtonBar.ButtonData.YES);
        var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Destino: "+target+". Feche o WadaHouse e diagnósticos. A operação restringe o ambiente à conta Windows atual e administradores/SYSTEM. A chave não será transferida a outra conta. Haverá solicitação explícita de elevação somente para esta manutenção.",confirm,ButtonType.CANCEL);dialog.setHeaderText("Corrigir permissões do ambiente?");dialog.initOwner(root.getScene().getWindow());if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=confirm)return;
        busy=true;AsyncAction.run(form,message,()->MaintenanceTools.repairPermissions(target),text->{busy=false;message.setText(text);},failure->{busy=false;UserFeedback.error(root,UserFeedback.description(failure));});
    }
    public boolean canClose(){if(busy){message.setText("Aguarde a operação em andamento. Os dados estão sendo protegidos.");return false;}return true;}
    public void dispose(){disposed=true;if(prepared!=null){prepared.close();prepared=null;}password.setText("");}
}
