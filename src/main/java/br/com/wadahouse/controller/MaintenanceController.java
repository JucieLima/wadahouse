package br.com.wadahouse.controller;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.backup.*;
import br.com.wadahouse.view.*;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component @Scope("prototype")
public final class MaintenanceController {
    @FXML private VBox root,deviceForm,backupForm;
    @FXML private CheckBox biometricEnabled,automatic;
    @FXML private ComboBox<String> port;
    @FXML private Spinner<Integer> hours,retention;
    @FXML private TextField destination;
    @FXML private PasswordInput backupPassword;
    @FXML private Label deviceStatus,sdkStatus,message,backupStatus,auditStatus;
    @FXML private TextArea diagnostic;
    @FXML private Button cancelAudit;
    @FXML private TableView<BackupService.Entry> history;
    @FXML private TableColumn<BackupService.Entry,String> backupDate,backupSize,backupVersion,backupFile,backupIntegrity;
    @FXML private TableView<BiometricIntegrityService.Conflict> conflicts;
    @FXML private TableColumn<BiometricIntegrityService.Conflict,String> firstId,firstStudent,firstFinger,firstOrigin,secondId,secondStudent,secondFinger,secondOrigin,comparison,situation;
    private final BackupService backups;private final BackupScheduler scheduler;private final BiometricPreferencesService preferences;
    private final StudentBiometricService biometrics;private final BiometricDeviceManager devices;private final AuthorizationService auth;private final SessionService session;
    private final long stamp;private BiometricPreferencesService.Settings bioBaseline;private BackupScheduler.Settings backupBaseline;
    private boolean disposed,busy,filling,promptOpen;private final AtomicBoolean canceled=new AtomicBoolean();
    public MaintenanceController(BackupService backups,BackupScheduler scheduler,BiometricPreferencesService preferences,StudentBiometricService biometrics,BiometricDeviceManager devices,AuthorizationService auth,SessionService session){
        this.backups=backups;this.scheduler=scheduler;this.preferences=preferences;this.biometrics=biometrics;this.devices=devices;this.auth=auth;this.session=session;stamp=session.generation();
    }
    private boolean valid(){return !disposed&&session.isCurrent(stamp)&&auth.can(Permission.MANAGE_ACADEMY_SETTINGS);}
    @FXML private void initialize(){
        if(!auth.can(Permission.MANAGE_ACADEMY_SETTINGS)){root.setVisible(false);root.setManaged(false);return;}
        boolean allowed=auth.can(Permission.MANAGE_BIOMETRICS);deviceForm.setVisible(allowed);deviceForm.setManaged(allowed);
        hours.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1,720,24));retention.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1,365,7));
        ViewBindings.column(backupDate,e->e.created().atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
        ViewBindings.column(backupSize,e->String.format(java.util.Locale.ROOT,"%.1f MiB",e.bytes()/1048576.0));ViewBindings.column(backupVersion,BackupService.Entry::version);ViewBindings.column(backupFile,BackupService.Entry::file);ViewBindings.column(backupIntegrity,BackupService.Entry::status);
        ViewBindings.column(firstId,BiometricIntegrityService.Conflict::first);ViewBindings.column(firstStudent,BiometricIntegrityService.Conflict::firstStudent);ViewBindings.column(firstFinger,BiometricIntegrityService.Conflict::firstFinger);ViewBindings.column(firstOrigin,BiometricIntegrityService.Conflict::firstOrigin);
        ViewBindings.column(secondId,BiometricIntegrityService.Conflict::second);ViewBindings.column(secondStudent,BiometricIntegrityService.Conflict::secondStudent);ViewBindings.column(secondFinger,BiometricIntegrityService.Conflict::secondFinger);ViewBindings.column(secondOrigin,BiometricIntegrityService.Conflict::secondOrigin);ViewBindings.column(comparison,BiometricIntegrityService.Conflict::result);ViewBindings.column(situation,BiometricIntegrityService.Conflict::situation);
        refresh();
    }
    @FXML private void refresh(){
        if(busy||!valid())return;
        work(root,()->{
            var schedule=scheduler.settings(stamp);var bio=auth.can(Permission.MANAGE_BIOMETRICS)?preferences.read(stamp):null;
            var sdk=bio==null?null:preferences.sdk(stamp);List<String> ports=List.of();String portWarning="";if(bio!=null)try{ports=preferences.ports(stamp);}catch(IllegalStateException failure){portWarning=failure.getMessage();}
            return new Object[]{schedule,bio,sdk,ports,backups.history(stamp),portWarning};
        },values->{
            filling=true;backupBaseline=(BackupScheduler.Settings)values[0];bioBaseline=(BiometricPreferencesService.Settings)values[1];
            automatic.setSelected(backupBaseline.enabled());destination.setText(backupBaseline.directory());hours.getValueFactory().setValue(backupBaseline.hours());retention.getValueFactory().setValue(backupBaseline.retention());backupPassword.setText("");
            if(bioBaseline!=null){biometricEnabled.setSelected(bioBaseline.enabled());port.getItems().setAll((List<String>)values[3]);port.setValue(bioBaseline.port());deviceStatus.setText("Nesta execução: "+(bioBaseline.effectiveEnabled()?"habilitada":"desabilitada")+" • "+bioBaseline.effectivePort()+". "+bioBaseline.source());sdkStatus.setText(((br.com.wadahouse.bootstrap.SdkInstallation.Status)values[2]).message());}
            renderHistory((List<BackupService.Entry>)values[4]);message.setText((String)values[5]);filling=false;
        });
    }
    @FXML private void refreshHistory(){work(backupForm,()->backups.history(stamp),this::renderHistory);}
    private void renderHistory(List<BackupService.Entry> entries){
        history.getItems().setAll(entries);
        var latest=entries.stream().filter(e->e.status().startsWith("SHA-256")).findFirst();
        if(latest.isEmpty())backupStatus.setText("Nenhum backup válido disponível no histórico. Crie uma cópia ou verifique um pacote externo existente.");
        else{var entry=latest.get();boolean old=entry.created().plus(java.time.Duration.ofHours(backupBaseline.hours())).isBefore(java.time.Instant.now());backupStatus.setText("Último backup disponível: "+entry.created()+(old?" • Desatualizado: crie uma nova cópia.":" • Hash inalterado desde a criação autenticada.")+" "+backupBaseline.message());}
    }
    private <T> void work(javafx.scene.Node owner,Callable<T> call,java.util.function.Consumer<T> success){
        if(busy||!valid())return;busy=true;
        AsyncAction.run(owner,message,call,value->{busy=false;if(valid())success.accept(value);},failure->{busy=false;if(valid()){if(!cancelAudit.isDisabled()){cancelAudit.setDisable(true);auditStatus.setText("Auditoria não concluída.");}if(failure instanceof BiometricDeviceManager.OperationCanceled){message.setText(failure.getMessage());auditStatus.setText("Auditoria cancelada antes da aquisição do leitor.");}else UserFeedback.error(root,UserFeedback.description(failure));}});
    }
    @FXML private void chooseDestination(){var chooser=new DirectoryChooser();chooser.setTitle("Destino dos backups criptografados");var chosen=chooser.showDialog(root.getScene().getWindow());if(chosen!=null)destination.setText(chosen.toString());}
    @FXML private void refreshPorts(){work(deviceForm,()->preferences.ports(stamp),ports->{String selected=portValue();port.getItems().setAll(ports);port.setValue(selected);message.setText(ports.isEmpty()?"Nenhuma porta serial encontrada. Confira o driver e o USB; você pode informar uma COM conhecida.":"Portas atualizadas.");});}
    private String portValue(){return port.isEditable()?port.getEditor().getText().strip():port.getValue();}
    @FXML private void saveBiometric(){
        boolean enabled=biometricEnabled.isSelected();String selected=portValue();work(deviceForm,()->{preferences.save(stamp,enabled,selected);return preferences.read(stamp);},saved->{bioBaseline=saved;message.setText("Configuração biométrica salva. Reinicie o WadaHouse para recriar o adaptador e aplicar a porta. Argumentos de suporte ainda têm prioridade.");});
    }
    private int number(Spinner<Integer> spinner){try{return Integer.parseInt(spinner.getEditor().getText().strip());}catch(Exception e){throw new IllegalArgumentException("Informe periodicidade e retenção com números inteiros válidos.");}}
    @FXML private void saveSchedule(){
        if(busy||!valid())return;
        int period,keep;Path target;try{period=number(hours);keep=number(retention);target=Path.of(destination.getText());}catch(Exception e){message.setText("Selecione o destino e informe periodicidade/retenção válidas.");return;}
        boolean enabled=automatic.isSelected();char[] secret=backupPassword.getText().toCharArray();backupPassword.setText("");
        work(backupForm,()->{scheduler.save(stamp,enabled,target,period,keep,secret);return scheduler.settings(stamp);},saved->{backupBaseline=saved;message.setText("Agendamento salvo. O WadaHouse precisa estar aberto; atrasos serão recuperados na próxima execução. Guarde a senha fora deste computador.");});
    }
    @FXML private void createBackup(){
        if(busy||!valid())return;
        Path target;try{target=Path.of(destination.getText());}catch(Exception e){message.setText("Selecione o diretório de destino.");return;}
        char[] secret=backupPassword.getText().toCharArray();backupPassword.setText("");work(backupForm,()->backups.create(stamp,target,secret),entry->{history.getItems().addFirst(entry);backupStatus.setText("Backup concluído e autenticado em "+entry.created()+" • "+entry.file());});
    }
    private Path selectedBackup(){var selected=history.getSelectionModel().getSelectedItem();if(selected!=null)return Path.of(selected.file());var chooser=new FileChooser();chooser.setTitle("Selecionar backup");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Backup WadaHouse","*.wbackup"));var file=chooser.showOpenDialog(root.getScene().getWindow());return file==null?null:file.toPath();}
    @FXML private void verifyBackup(){if(busy||!valid())return;Path file=selectedBackup();if(file==null)return;char[] secret=backupPassword.getText().toCharArray();backupPassword.setText("");work(backupForm,()->backups.verify(stamp,file,secret),verified->message.setText("Backup autenticado e íntegro: "+verified.files()+" arquivos; SQLite válido; "+verified.templates()+" templates descriptografados e conferidos. Leitor não acessado."));}
    @FXML private void exportBackup(){
        var entry=history.getSelectionModel().getSelectedItem();if(entry==null){message.setText("Selecione no histórico a cópia que deseja exportar.");return;}
        var chooser=new FileChooser();chooser.setTitle("Exportar cópia criptografada");chooser.setInitialFileName(Path.of(entry.file()).getFileName().toString());var file=chooser.showSaveDialog(root.getScene().getWindow());if(file!=null)work(backupForm,()->{backups.export(stamp,entry,file.toPath());return true;},ok->message.setText("Cópia externa conferida por SHA-256. Guarde também a senha de recuperação em local seguro."));
    }
    @FXML private void restoreBackup(){
        if(busy)return;var selected=history.getSelectionModel().getSelectedItem();try{MaintenanceTools.recovery(backups.root(),selected==null?null:Path.of(selected.file()));message.setText("Assistente independente aberto. Feche o WadaHouse normalmente antes de efetivar a recuperação; seus dados anteriores serão preservados.");}catch(Exception e){UserFeedback.error(root,"Não foi possível abrir o assistente. Use Restore-WadaHouse.ps1 da instalação com o aplicativo fechado.");}
    }
    @FXML private void verifyLocal(){work(deviceForm,biometrics::verifyLocalIntegrity,checked->message.setText("Integridade local: "+checked.valid()+" de "+checked.total()+" templates autenticados e conferidos. "+(checked.complete()?"Nenhuma falha detectada. Leitor não acessado.":String.join("\n",checked.failures()))));}
    @FXML private void audit(){
        if(busy||!valid())return;canceled.set(false);cancelAudit.setDisable(false);long[] last={0};
        work(deviceForm,()->devices.exclusive("auditoria de duplicidades",()->biometrics.auditDuplicates(canceled::get,text->{long now=System.nanoTime();if(now-last[0]>150_000_000){last[0]=now;Platform.runLater(()->{if(valid())auditStatus.setText(text);});}}),canceled::get),audit->{cancelAudit.setDisable(true);conflicts.getItems().setAll(audit.conflicts());auditStatus.setText(audit.message()+" "+audit.compared()+" de "+audit.planned()+" pares. "+audit.conflicts().size()+" possíveis conflitos.");});
    }
    @FXML private void cancelAudit(){canceled.set(true);cancelAudit.setDisable(true);auditStatus.setText("Cancelamento solicitado. Aguardando a comparação atual terminar com segurança…");}
    @FXML private void diagnose(){
        work(deviceForm,()->{
            var saved=preferences.read(stamp);var sdk=preferences.sdk(stamp);StringBuilder text=new StringBuilder("WadaHouse "+BackupArchive.version()+"\nJava "+System.getProperty("java.version")+" • "+System.getProperty("os.arch")+"\nSDK: "+sdk.message()+"\nPorta efetiva: "+saved.effectivePort()+"\nBiometria: "+saved.effectiveEnabled()+"\n");
            if(saved.effectiveEnabled())try{var device=devices.testCommunication();text.append("GetDeviceInfo confirmado pelo adaptador (SUCCESS=0); conexão exclusiva reutilizada; modelo=").append(device.model()).append("; firmware=").append(device.firmware()).append("\n");}catch(RuntimeException e){text.append("Comunicação não confirmada: ").append(UserFeedback.description(e)).append('\n');}
            else text.append("Comunicação não iniciada: biometria desabilitada nesta execução.\n");
            text.append("Estado operacional: ").append(devices.snapshot().message()).append('\n');
            text.append(BiometricHostDiagnostics.services()).append('\n');
            text.append("BioUSB é informativo; não é iniciado/parado por este diagnóstico. Consulte também a ferramenta independente para o relatório nativo detalhado.\n");return text.toString();
        },text->diagnostic.setText(text));
    }
    @FXML private void exportDiagnostic(){
        if(diagnostic.getText().isBlank()){message.setText("Execute o diagnóstico antes de exportar.");return;}
        var chooser=new FileChooser();chooser.setInitialFileName("WadaHouse-diagnostico.txt");var file=chooser.showSaveDialog(root.getScene().getWindow());if(file==null)return;String text=diagnostic.getText();work(deviceForm,()->{Files.writeString(file.toPath(),text,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);return true;},ok->message.setText("Relatório UTF-8 exportado sem templates, chaves, senhas ou dados de alunos."));
    }
    @FXML private void restart(){
        if(busy||!valid())return;var yes=new ButtonType("Fechar com segurança e reiniciar",ButtonBar.ButtonData.YES);
        var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"O WadaHouse solicitará o encerramento normal, protegendo alterações não salvas e aguardando a liberação do leitor. A nova execução usará as configurações salvas e o mesmo diretório de dados; argumentos temporários de suporte não serão reaplicados.",yes,ButtonType.CANCEL);dialog.initOwner(root.getScene().getWindow());dialog.setHeaderText("Aplicar configurações na próxima execução?");
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=yes)return;
        try{MaintenanceTools.restart(backups.root());var window=root.getScene().getWindow();window.fireEvent(new WindowEvent(window,WindowEvent.WINDOW_CLOSE_REQUEST));}catch(Exception e){UserFeedback.error(root,"Não foi possível preparar o reinício. Feche o aplicativo normalmente e abra-o pelo atalho instalado.");}
    }
    @FXML private void installSdkDirectory(){var chooser=new DirectoryChooser();chooser.setTitle("Selecionar pasta oficial do SDK 1.7.0");var directory=chooser.showDialog(root.getScene().getWindow());if(directory!=null)installSdk(directory.toPath(),false);}
    @FXML private void installSdkArchive(){var chooser=new FileChooser();chooser.setTitle("Selecionar ZIP oficial do SDK 1.7.0");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SDK oficial","*.zip"));var archive=chooser.showOpenDialog(root.getScene().getWindow());if(archive!=null)installSdk(archive.toPath(),true);}
    private void installSdk(Path path,boolean archive){
        if(busy||!valid())return;
        var install=new ButtonType("Validar e instalar SDK",ButtonBar.ButtonData.YES);var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Use somente o SDK obtido legitimamente do fabricante. Confirme seu direito de uso local. A instalação exige elevação somente para gravar a área protegida de bibliotecas; não instala driver, BioUSB ou firmware silenciosamente.\nOrigem: "+path,install,ButtonType.CANCEL);dialog.initOwner(root.getScene().getWindow());dialog.setHeaderText("Instalar componentes externos?");if(dialog.showAndWait().orElse(ButtonType.CANCEL)!=install)return;
        work(deviceForm,()->MaintenanceTools.installSdk(path,archive),text->{message.setText(text);sdkStatus.setText("SDK instalado e validado. Reinicie o aplicativo sem elevação para carregá-lo.");});
    }
    public boolean dirty(){
        if(filling)return false;boolean bio=bioBaseline!=null&&(biometricEnabled.isSelected()!=bioBaseline.enabled()||!Objects.equals(portValue(),bioBaseline.port()));
        boolean backup=backupBaseline!=null&&(automatic.isSelected()!=backupBaseline.enabled()||!destination.getText().equals(backupBaseline.directory())||!hours.getEditor().getText().equals(Integer.toString(backupBaseline.hours()))||!retention.getEditor().getText().equals(Integer.toString(backupBaseline.retention()))||!backupPassword.getText().isEmpty());return bio||backup;
    }
    public void requestLeave(String destination,Runnable after){
        if(busy){message.setText("Aguarde a operação de manutenção em andamento antes de sair.");return;}
        if(promptOpen)return;
        if(!dirty()){after.run();return;}
        var discard=new ButtonType("Descartar alterações",ButtonBar.ButtonData.NO);var save=new ButtonType("Salvar e continuar",ButtonBar.ButtonData.YES);var dialog=new AppDialog(Alert.AlertType.CONFIRMATION,"Há alterações não salvas em dispositivos ou backup. Destino: "+destination+". A senha preenchida não será exibida.",discard,ButtonType.CANCEL,save);dialog.initOwner(root.getScene().getWindow());dialog.setHeaderText("Alterações de manutenção não salvas");
        promptOpen=true;
        dialog.setOnHidden(e->{promptOpen=false;if(dialog.getResult()==discard){
            filling=true;backupPassword.setText("");if(bioBaseline!=null){biometricEnabled.setSelected(bioBaseline.enabled());port.setValue(bioBaseline.port());}if(backupBaseline!=null){automatic.setSelected(backupBaseline.enabled());this.destination.setText(backupBaseline.directory());hours.getValueFactory().setValue(backupBaseline.hours());retention.getValueFactory().setValue(backupBaseline.retention());}filling=false;after.run();
        }else if(dialog.getResult()==save)saveAndLeave(after);});dialog.show();
    }
    private void saveAndLeave(Runnable after){
        boolean enabled=biometricEnabled.isSelected(),auto=automatic.isSelected();String selected=portValue();int period,keep;Path target;
        try{period=number(hours);keep=number(retention);target=Path.of(this.destination.getText());}catch(Exception e){message.setText("Confira o destino, a periodicidade e a retenção antes de salvar.");return;}
        char[] secret=backupPassword.getText().toCharArray();backupPassword.setText("");
        work(root,()->{scheduler.save(stamp,auto,target,period,keep,secret);if(bioBaseline!=null)preferences.save(stamp,enabled,selected);return new Object[]{scheduler.settings(stamp),bioBaseline==null?null:preferences.read(stamp)};},ok->{backupBaseline=(BackupScheduler.Settings)ok[0];bioBaseline=(BiometricPreferencesService.Settings)ok[1];after.run();});
    }
    public void dispose(){disposed=true;canceled.set(true);backupPassword.setText("");}
}
