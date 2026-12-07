package distribution;

import br.com.wadahouse.config.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.BiometricReader;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.stage.Stage;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** External packaging fixture. Never copied into the app-image or installer. */
public class DistributionSmoke {
 static Stage stage;
 static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
 static ConfigurableApplicationContext start(Path root){return start(root,false);}
 static ConfigurableApplicationContext start(Path root,boolean enabled){return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE).headless(false).run("--spring.profiles.active=production","--wadahouse.data-dir="+root,"--wadahouse.automation.enabled=false","--wadahouse.biometric.enabled="+enabled);}
 public static void main(String[] args)throws Exception{
  Path root=Path.of(args[0]).toAbsolutePath(),evidence=Path.of(args[1]).toAbsolutePath();
  if(Files.exists(root))throw new IllegalArgumentException("Only a NEW isolated smoke directory is allowed.");
  Files.createDirectories(evidence);
  var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(15,TimeUnit.SECONDS);
  Path portable=null;
  String secret="Homologação local 42! "+UUID.randomUUID().toString().substring(0,12);
  try{
   try(var context=start(root)){
    check(context.getEnvironment().matchesProfiles("production"),"Production profile");
    check(context.getBean(BuildProperties.class).getVersion().equals(args[2]),"Build version");
    check(context.getBeansOfType(BiometricReader.class).isEmpty(),"No reader without SDK/configuration");
    check(DistributionSmoke.class.getClassLoader().getResource("CIDBio/CIDBio.class")==null,"Proprietary SDK must not be redistributed");
    check(DistributionSmoke.class.getClassLoader().getResource("br/com/wadahouse/service/DeveloperProvisioning.class")==null,"No developer provisioning in the image");
    var jdbc=context.getBean(JdbcTemplate.class);check(jdbc.queryForObject("SELECT count(*) FROM app_user",Integer.class)==0,"No demo accounts");
    fx(()->{FxmlViews.load("/fxml/initial-setup.fxml",new br.com.wadahouse.controller.InitialSetupController(context.getBean(InitialSetupService.class),context.getBean(AccessRecoveryService.class),()->{}));stage=new Stage();context.getBean(MainWindow.class).show(stage);return null;});
    await(()->String.valueOf(stage.getTitle()).contains("Configuração inicial"));
    for(var theme:VisualTheme.values())fx(()->{ThemeManager.current().apply(theme);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();snapshot(stage.getScene().getRoot(),evidence.resolve("setup-"+theme.name()+".png"));return null;});
    var setup=context.getBean(InitialSetupService.class);check(setup.state()==InitialSetupService.State.NEW,"First-run wizard");
    var code=context.getBean(AccessRecoveryService.class).prepareCode();
    try{setup.finish(new InitialSetupService.Request("Academia fictícia de homologação","Natal","RN","homologacao.local","Operador fictício","",secret,secret,"ORIGINAL"),code,true);}finally{code.clear();}
    check(setup.state()==InitialSetupService.State.READY,"Persisted first configuration");
    check(jdbc.queryForObject("SELECT count(*) FROM app_user WHERE role='DEVELOPER'",Integer.class)==0,"No developer account");
    var report=new ReportService();byte[] pdf=report.pdf(new ReportService.RecoveryDocument("Academia fictícia São João","Conta fictícia (@teste.local)","ABCD-EFGH-JKLM-NPQR-STUV-WXYZ-2345-6789",Instant.EPOCH,ZoneId.of("America/Fortaleza")));
    check(new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"),"PDF output");
    try(var reader=new com.lowagie.text.pdf.PdfReader(pdf)){check(reader.getNumberOfPages()==1,"PDF single page");check(new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1).contains("São João"),"Embedded fonts/accents");}
    Files.write(evidence.resolve("recovery-fictitious.pdf"),pdf);
    fx(()->{stage.hide();return null;});
   }
   try(var context=start(root)){
    check(context.getBean(InitialSetupService.class).state()==InitialSetupService.State.READY,"Existing installation after restart");
    context.getBean(AuthenticationService.class).login("homologacao.local",secret);
    var studentPage=fx(()->context.getBean(StudentView.class).create());await(()->!studentPage.isDisabled());
    var userPage=fx(()->context.getBean(UserManagementView.class).create());await(()->!userPage.isDisabled());
    check(context.getBean(StudentService.class).search("",null).isEmpty(),"Academic services without SDK");
    check(context.getBean(UserManagementService.class).list().size()==1,"Administrative services without SDK");
    check(java.awt.print.PrinterJob.getPrinterJob()!=null,"AWT Windows print infrastructure");
    var maintenance=context.getBean(br.com.wadahouse.controller.MaintenanceController.class);
    Parent maintenancePage=fx(()->FxmlViews.load("/fxml/maintenance-settings.fxml",maintenance));await(()->!maintenancePage.isDisabled());fx(()->{maintenance.dispose();return null;});
    var backups=context.getBean(br.com.wadahouse.service.backup.BackupService.class);long stamp=context.getBean(SessionService.class).generation();
    var copy=backups.create(stamp,evidence,"Portable fixture password 92!".toCharArray());portable=Path.of(copy.file());
    check(backups.verify(stamp,portable,"Portable fixture password 92!".toCharArray()).templates()==0,"Private-runtime authenticated backup and local cryptography");

    System.out.println("ACADEMIC_ADMIN_FXML_NO_SDK_OK; AWT_PRINT_INFRASTRUCTURE_OK (no physical print).");
    fx(()->{stage=new Stage();context.getBean(MainWindow.class).show(stage);return null;});
    await(()->String.valueOf(stage.getTitle()).contains("Acesso à Academia"));
    check(context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM app_user",Integer.class)==1,"Persistent account, no duplicates");
    fx(()->{snapshot(stage.getScene().getRoot(),evidence.resolve("existing-login.png"));stage.hide();return null;});
   }
   try(var context=start(root,true)){
    check(context.getBean(BiometricReader.class) instanceof br.com.wadahouse.service.biometric.UnavailableBiometricReader,"Missing SDK fallback");
    context.getBean(AuthenticationService.class).login("homologacao.local",secret);
    check(context.getBean(UserManagementService.class).list().size()==1,"Administration with biometrics enabled, SDK absent");
    boolean failed=false;try{context.getBean(BiometricReader.class).initialize().join();}catch(CompletionException expected){failed=true;}check(failed,"Unavailable reader reports failure");
    System.out.println("ENABLED_WITHOUT_SDK_ADMIN_OK; lock acquired once, clean restart.");
   }
   var recovery=new br.com.wadahouse.service.backup.OfflineRecovery();Path restored=root.resolveSibling("portable-restored");
   try(var prepared=recovery.prepare(portable,"Portable fixture password 92!".toCharArray())){recovery.restore(prepared,restored,true);}
   try(var recovered=start(restored)){recovered.getBean(AuthenticationService.class).login("homologacao.local",secret);check(recovered.getBean(UserManagementService.class).list().size()==1,"Portable offline restore and login");}
   System.out.println("PORTABLE_ENCRYPTED_BACKUP_RESTORE_PRIVATE_RUNTIME_OK");
   // A missing database from a completed installation must not become a new wizard.
   Path missing=root.resolveSibling(root.getFileName()+"-missing");SecureStorage.ensureRoot(missing);Files.createDirectories(missing.resolve("config"));Files.copy(root.resolve("config/installation.properties"),missing.resolve("config/installation.properties"));
   boolean refused=false;try(var ignored=start(missing)){}catch(RuntimeException expected){refused=true;}check(refused,"Missing existing DB must be refused");
   check(!Files.exists(missing.resolve("database/wadahouse.db")),"Missing DB was not recreated");
   System.out.println("DISTRIBUTION_SMOKE_OK: private runtime; production; no SDK/developer/demo; wizard; both themes; SQLite; protected key; PDF; restart/login; missing DB refusal.");
  }finally{fx(()->{for(var w:List.copyOf(javafx.stage.Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();}
 }
 static void await(BooleanSupplier condition)throws Exception{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>until)throw new AssertionError("UI startup did not complete");Thread.sleep(50);}}
 static <T>T fx(Callable<T> work)throws Exception{var task=new FutureTask<T>(work);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
 static void snapshot(Parent root,Path file)throws Exception{var image=root.snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)bitmap.setRGB(x,y,image.getPixelReader().getArgb(x,y));javax.imageio.ImageIO.write(bitmap,"png",file.toFile());}
}
