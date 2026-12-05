package br.com.wadahouse;

import br.com.wadahouse.service.*;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.settingsUiTest",matches="true")
class AcademySettingsUiTest {
    @TempDir Path directory;
    private Stage stage;
    private AcademySettingsView.Page page;

    @Test void institutionalFormValidationLogoLayoutsAndNavigationGuards() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);var jdbc=context.getBean(JdbcTemplate.class);
            fx(()->{
                // Real application shell; a directly loaded page gives the test its controller for native-file selection callbacks.
                var loader=new FXMLLoader(MainWindow.class.getResource("/fxml/main-window.fxml"));loader.setControllerFactory(context::getBean);
                Parent shell=loader.load();page=AcademySettingsView.create(service,context.getBean(BiometricDeviceManager.class),context.getBean(AuthorizationService.class),context.getBean(BiometricKeyService.class));
                ((StackPane)loader.getNamespace().get("content")).getChildren().setAll(page.root());
                ((Label)loader.getNamespace().get("pageTitle")).setText("Configurações da Academia");
                ((Label)loader.getNamespace().get("pageSubtitle")).setText("Gerencie os dados institucionais e as informações operacionais da academia.");
                ((ToggleButton)loader.getNamespace().get("dashboard")).setSelected(false);
                ((Button)loader.getNamespace().get("settings")).pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("current-page"),true);
                stage=new Stage();stage.setScene(new Scene(shell,1366,768));stage.show();return null;
            });awaitLoaded();
            await(()->"Ausente".equals(((Label)find("academy-key-state")).getText()));
            fx(()->{assertThat(find("academy-key-section").isVisible()).isTrue();assertThat(find("academy-key-initialize").isDisabled()).isFalse();click("academy-key-initialize");choice("academy-key-initialize-dialog","Cancelar");return null;});
            assertThat(directory.resolve("secrets/biometric.key")).doesNotExist();
            fx(()->{click("academy-key-initialize");choice("academy-key-initialize-dialog","Inicializar chave");return null;});
            await(()->"Disponível".equals(((Label)find("academy-key-state")).getText()));
            byte[] originalKey=Files.readAllBytes(directory.resolve("secrets/biometric.key"));
            fx(()->{assertThat(find("academy-key-initialize").isDisabled()).isTrue();assertThat(find("academy-save").isDisabled()).isTrue();return null;});
            fx(()->{fill("academy-name","Rascunho preservado");page.controller().selectKey(directory.resolve("secrets/biometric.key"));return null;});
            await(()->!find("academy-key-section").isDisabled());
            fx(()->{assertThat(input("academy-name").getText()).isEqualTo("Rascunho preservado");assertThat(((Label)find("academy-key-message")).getText()).contains("Chave existente selecionada");fill("academy-name","");return null;});
            assertThat(Files.readAllBytes(directory.resolve("secrets/biometric.key"))).isEqualTo(originalKey);
            fx(()->{
                assertThat(input("academy-name").getText()).isEmpty();assertThat(find("academy-save").isDisabled()).isTrue();
                assertThat(((TextField)find("academy-instagram")).getPromptText()).isEqualTo("@perfil");
                assertThat(find("academy-default-logo").isVisible()).isTrue();assertThat(find("academy-errors").isVisible()).isFalse();
                assertThat(find("academy-reader-section").isVisible()).isTrue();assertThat(find("academy-reader-section").isManaged()).isTrue();
                assertThat(((Label)find("academy-reader-state")).getText()).isNotBlank();
                for(String id:List.of("academy-reader-test","academy-reader-identify","academy-reader-info","academy-reader-reconnect"))
                    assertThat(((ButtonBase)find(id)).getText()).isNotBlank();
                input("academy-name").requestFocus();press(input("academy-name"),KeyCode.TAB,false);
                assertThat(input("academy-tradeName").isFocused()).isTrue();
                press(input("academy-tradeName"),KeyCode.TAB,true);assertThat(input("academy-name").isFocused()).isTrue();
                fill("academy-email","inválido");click("academy-save");
                assertThat(((Label)find("academy-error-count")).getText()).contains("2 campo(s)");
                assertThat(input("academy-name").isFocused()).isTrue();
                fill("academy-name","Academia da interface");assertThat(((Label)find("academy-preview-name")).getText()).isEqualTo("Academia da interface");
                fill("academy-email","contato@example.com");fill("academy-cnpj","12abc34501de35");fill("academy-postalCode","59000000");
                fill("academy-city","Natal");combo("academy-state").setValue("RN");
                assertThat(((ComboBox<?>)find("academy-enrollment-strategy")).getValue()).isEqualTo(br.com.wadahouse.model.EnrollmentStrategy.MANAGED);
                ((ComboBox)find("academy-enrollment-strategy")).setValue(br.com.wadahouse.model.EnrollmentStrategy.CONVENTIONAL);
                ((br.com.wadahouse.view.PhoneInput)find("phone")).setText("(84) 3333-1234");
                fill("academy-opensAt","22:00");fill("academy-closesAt","06:00");fill("academy-attendanceTarget","88,5");
                find("academy-monday").requestFocus();press(find("academy-monday"),KeyCode.SPACE,false);
                assertThat(((ToggleButton)find("academy-monday")).isSelected()).isTrue();
                click("academy-save");return null;
            });awaitLoaded();
            assertThat(service.load(service.sessionStamp()).data().attendanceTarget()).isEqualTo("88.5");
            fx(()->{assertThat(input("academy-cnpj").getText()).isEqualTo("12.ABC.345/01DE-35");assertThat(((Label)find("academy-result")).getText()).contains("salvas com sucesso");assertThat(find("academy-save").isDisabled()).isTrue();return null;});

            fx(()->{
                ((CheckBox)find("academy-soundEnabled")).fire();
                ((Slider)find("academy-soundVolume")).setValue(23);
                assertThat(find("academy-save").isDisabled()).isFalse();click("academy-save");return null;
            });awaitLoaded();
            assertThat(service.load(service.sessionStamp()).sound()).isEqualTo(new br.com.wadahouse.model.SoundPreferences(false,23));
            fx(()->{((Slider)find("academy-soundVolume")).setValue(80);click("academy-cancel");choice("academy-cancel-dialog","Descartar alterações");return null;});awaitLoaded();
            fx(()->{assertThat(((Slider)find("academy-soundVolume")).getValue()).isEqualTo(23);click("academy-testSound");assertThat(((Label)find("academy-result")).getText()).contains("Habilite");return null;});
            Path image=directory.resolve("logo.png");var bitmap=new java.awt.image.BufferedImage(240,140,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g=bitmap.createGraphics();g.setColor(new java.awt.Color(0,106,101));g.fillRoundRect(0,0,240,140,25,25);g.setColor(java.awt.Color.WHITE);g.setFont(new java.awt.Font("SansSerif",java.awt.Font.BOLD,24));g.drawString("ACADEMIA",45,78);g.dispose();javax.imageio.ImageIO.write(bitmap,"png",image.toFile());
            fx(()->{page.controller().selectLogo(image);return null;});awaitLoaded();
            fx(()->{assertThat(find("academy-logo").isVisible()).isTrue();assertThat(find("academy-default-logo").isVisible()).isFalse();return null;});
            assertThat(service.load(service.sessionStamp()).logo()).isNull();
            fx(()->{click("academy-save");return null;});awaitLoaded();
            byte[] savedLogo=service.load(service.sessionStamp()).logo();assertThat(savedLogo).isNotEmpty();
            fx(()->{click("academy-remove-logo");assertThat(find("academy-default-logo").isVisible()).isTrue();click("academy-cancel");((Button)dialog("academy-cancel-dialog").lookupButton(ButtonType.CANCEL)).fire();assertThat(find("academy-default-logo").isVisible()).isTrue();click("academy-cancel");choice("academy-cancel-dialog","Descartar alterações");return null;});awaitLoaded();
            fx(()->{assertThat(find("academy-logo").isVisible()).isTrue();assertThat(find("academy-save").isDisabled()).isTrue();return null;});
            Path bad=directory.resolve("bad.png");Files.writeString(bad,"arquivo inválido");
            fx(()->{page.controller().selectLogo(bad);return null;});awaitLoaded();closeFeedback();
            fx(()->{assertThat(((ImageView)find("academy-logo")).getImage()).isNotNull();assertThat(((Label)find("academy-result")).getText()).contains("imagem válida");return null;});
            jdbc.execute("CREATE TRIGGER test_academy_ui_failure BEFORE UPDATE ON academy_settings WHEN NEW.name='Falha de gravação' BEGIN SELECT RAISE(ABORT,'test failure'); END");
            fx(()->{fill("academy-name","Falha de gravação");click("academy-save");return null;});awaitLoaded();closeFeedback();
            fx(()->{assertThat(input("academy-name").getText()).isEqualTo("Falha de gravação");assertThat(((Label)find("academy-result")).getText()).contains("rascunho foi mantido");return null;});
            jdbc.execute("DROP TRIGGER test_academy_ui_failure");
            fx(()->{click("academy-cancel");choice("academy-cancel-dialog","Descartar alterações");return null;});awaitLoaded();

            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});
                await(()->stage.getScene().getWidth()>size[0]-40&&stage.getScene().getWidth()<=size[0]&&stage.getScene().getHeight()>size[1]-70);
                fx(()->{
                    stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();var root=page.root();double width=root.getWidth();
                    input("academy-name").requestFocus();press(input("academy-name"),KeyCode.TAB,false);
                    assertThat(input("academy-tradeName").isFocused()).isTrue();
                    press(input("academy-tradeName"),KeyCode.TAB,true);assertThat(input("academy-name").isFocused()).isTrue();
                    find("academy-monday").requestFocus();press(find("academy-monday"),KeyCode.SPACE,false);
                    assertThat(((ToggleButton)find("academy-monday")).isSelected()).isFalse();
                    press(find("academy-monday"),KeyCode.SPACE,false);assertThat(((ToggleButton)find("academy-monday")).isSelected()).isTrue();
                    for(Node n:root.lookupAll(".text-field")){
                        if(n.isVisible()){var b=root.sceneToLocal(n.localToScene(n.getBoundsInLocal()));assertThat(b.getMinX()).isGreaterThanOrEqualTo(0);assertThat(b.getMaxX()).isLessThanOrEqualTo(width+1);}
                    }
                    ScrollPane scroll=outerScroll();scroll.setVvalue(0);stage.getScene().getRoot().layout();screenshot("academy-"+size[0]+"x"+size[1]+"-top");
                    scroll.setVvalue(1);stage.getScene().getRoot().layout();
                    for(String id:List.of("academy-soundEnabled","academy-soundVolume","academy-testSound",
                            "academy-key-state","academy-key-path","academy-key-message","academy-key-refresh","academy-key-locate","academy-key-initialize",
                            "academy-reader-state","academy-reader-model","academy-reader-serial","academy-reader-port",
                            "academy-reader-firmware","academy-reader-sdk","academy-reader-timeout","academy-reader-buzzer",
                            "academy-reader-mode","academy-reader-templates","academy-reader-test","academy-reader-identify","academy-enrollment-strategy",
                            "academy-reader-info","academy-reader-reconnect")){
                        var bounds=root.sceneToLocal(find(id).localToScene(find(id).getBoundsInLocal()));assertThat(bounds.getMinX()).isGreaterThanOrEqualTo(0);assertThat(bounds.getMaxX()).isLessThanOrEqualTo(width+1);
                    }
                    ((Slider)find("academy-soundVolume")).requestFocus();press(find("academy-soundVolume"),KeyCode.RIGHT,false);
                    assertThat(((Slider)find("academy-soundVolume")).getValue()).isGreaterThan(23);((Slider)find("academy-soundVolume")).setValue(23);
                    var viewport=scroll.lookup(".viewport");assertThat(viewport.localToScene(viewport.getBoundsInLocal()).contains(find("academy-save").localToScene(find("academy-save").getBoundsInLocal()))).isTrue();
                    screenshot("academy-"+size[0]+"x"+size[1]+"-bottom");
                    Node keySection=find("academy-key-section");
                    var sectionBounds=scroll.getContent().sceneToLocal(keySection.localToScene(keySection.getBoundsInLocal()));
                    double range=scroll.getContent().getBoundsInLocal().getHeight()-scroll.getViewportBounds().getHeight();
                    scroll.setVvalue(Math.max(0,Math.min(1,(sectionBounds.getMinY()-12)/range)));stage.getScene().getRoot().layout();
                    var visibleBounds=scroll.lookup(".viewport").localToScene(scroll.lookup(".viewport").getBoundsInLocal());
                    assertThat(visibleBounds.contains(find("academy-key-locate").localToScene(find("academy-key-locate").getBoundsInLocal()))).isTrue();
                    find("academy-key-refresh").requestFocus();press(find("academy-key-refresh"),KeyCode.TAB,false);assertThat(find("academy-key-locate").isFocused()).isTrue();
                    press(find("academy-key-locate"),KeyCode.TAB,true);assertThat(find("academy-key-refresh").isFocused()).isTrue();
                    var readerLabels=find("academy-reader-section").lookupAll(".muted").stream().toList();
                    for(int i=0;i<readerLabels.size();i++)for(int j=0;j<i;j++)
                        assertThat(readerLabels.get(i).localToScene(readerLabels.get(i).getBoundsInLocal()).intersects(readerLabels.get(j).localToScene(readerLabels.get(j).getBoundsInLocal()))).isFalse();
                    screenshot("academy-"+size[0]+"x"+size[1]+"-key-security");return null;
                });
            }
            fx(()->{fill("academy-name","");fill("academy-email","inválido");click("academy-save");return null;});
            fx(()->{outerScroll().setVvalue(0);stage.getScene().getRoot().layout();screenshot("academy-errors");return null;});
            fx(()->{fill("academy-name","Academia da interface");fill("academy-email","contato@example.com");return null;});

            var current=service.load(service.sessionStamp());
            service.save(service.sessionStamp(),current.revision(),AcademySettingsServiceTest.data(Map.of(
                "name","Academia da interface","phone","8433331234","cnpj","12ABC34501DE35")),current.logo());

            fx(()->{
                context.getBean(AuthenticationService.class).logout();page.controller().selectLogo(image);
                assertThat(find("academy-result").isVisible()).isTrue();assertThat(((Label)find("academy-result")).getText()).contains("sessão mudou");
                assertThat(find("academy-form").isDisabled()).isTrue();return null;
            });

            // Re-open through the real menu and exercise the application's single navigation guard.
            fx(()->{context.getBean(MainWindow.class).show(stage);fill("login-username","jucie");fill("login-password",TestSupport.PASSWORD);click("login-submit");return null;});
            await(()->find("nav-settings")!=null);
            fx(()->{click("nav-settings");return null;});awaitLoaded();
            fx(()->{assertThat(find("academy-save").isDisabled()).isTrue();assertThat(input("academy-cnpj").getText()).isEqualTo("12.ABC.345/01DE-35");return null;});
            fx(()->{fill("academy-name","Rascunho");click("nav-account");choice("academy-unsaved-dialog","Continuar editando");assertThat(input("academy-name").getText()).isEqualTo("Rascunho");click("nav-account");choice("academy-unsaved-dialog","Salvar e continuar");return null;});
            await(()->find("account-tabs")!=null&&!find("account-tabs").isDisabled());
            assertThat(service.load(service.sessionStamp()).data().name()).isEqualTo("Rascunho");
            fx(()->{click("nav-settings");return null;});awaitLoaded();
            fx(()->{fill("academy-name","");click("nav-dashboard");choice("academy-unsaved-dialog","Salvar e continuar");assertThat(find("academy-root")).isNotNull();assertThat(find("academy-errors").isVisible()).isTrue();fill("academy-name","Descartado");click("nav-dashboard");choice("academy-unsaved-dialog","Descartar alterações");assertThat(find("academy-root")).isNull();click("nav-settings");return null;});awaitLoaded();
            fx(()->{fill("academy-name","Rascunho ao fechar");stage.fireEvent(new WindowEvent(stage,WindowEvent.WINDOW_CLOSE_REQUEST));choice("academy-unsaved-dialog","Continuar editando");assertThat(stage.isShowing()).isTrue();click("logout");choice("academy-unsaved-dialog","Continuar editando");assertThat(input("academy-name").getText()).contains("Rascunho");click("logout");choice("academy-unsaved-dialog","Descartar alterações");assertThat(find("login-username")).isNotNull();return null;});
            jdbc.update("UPDATE app_user SET role='STUDENT' WHERE username='jucie'");
            fx(()->{fill("login-username","jucie");fill("login-password",TestSupport.PASSWORD);click("login-submit");return null;});await(()->find("nav-settings")!=null);
            fx(()->{assertThat(find("nav-settings").isVisible()).isFalse();assertThat(find("nav-settings").isManaged()).isFalse();assertThat(find("academy-root")).isNull();stage.hide();return null;});
        }finally{fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();}
    }
    private Node find(String id){return stage.getScene().lookup("#"+id);}
    private TextInputControl input(String id){return (TextInputControl)find(id);}
    private void fill(String id,String text){input(id).setText(text);}
    private void click(String id){((ButtonBase)find(id)).fire();}
    private void press(Node node,KeyCode code,boolean shift){
        node.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,shift,false,false,false));
        node.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED,"","",code,shift,false,false,false));
    }
    @SuppressWarnings("unchecked") private ComboBox<String> combo(String id){return (ComboBox<String>)find(id);}
    private ScrollPane outerScroll(){for(Node p=page.root().getParent();p!=null;p=p.getParent())if(p instanceof ScrollPane pane)return pane;throw new AssertionError("Sem rolagem");}
    private DialogPane dialog(String id){return Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()).map(w->w.getScene().getRoot()).filter(n->n instanceof DialogPane&&id.equals(n.getId())).map(n->(DialogPane)n).findFirst().orElseThrow();}
    private void choice(String id,String text){var pane=dialog(id);((Button)pane.lookupButton(pane.getButtonTypes().stream().filter(t->t.getText().equals(text)).findFirst().orElseThrow())).fire();}
    private void awaitLoaded()throws Exception{await(()->find("academy-form")!=null&&!find("academy-form").isDisabled());}
    private void closeFeedback()throws Exception{fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane p&&"user-feedback".equals(p.getId()))((Button)p.lookupButton(ButtonType.OK)).fire();return null;});}
    private void await(BooleanSupplier check)throws Exception{long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(!fx(check::getAsBoolean)){if(System.nanoTime()>deadline)throw new AssertionError("Tempo excedido nas configurações");Thread.sleep(50);}}
    private <T>T fx(Callable<T> call)throws Exception{var task=new FutureTask<>(call);Platform.runLater(task);return task.get(25,TimeUnit.SECONDS);}
    private void screenshot(String name)throws Exception{
        var image=stage.getScene().getRoot().snapshot(null,null);var output=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var pixels=image.getPixelReader();for(int y=0;y<output.getHeight();y++)for(int x=0;x<output.getWidth();x++)output.setRGB(x,y,pixels.getArgb(x,y));
        Path path=Path.of("target","academy-settings",name+".png");Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(output,"png",path.toFile());
    }
}
