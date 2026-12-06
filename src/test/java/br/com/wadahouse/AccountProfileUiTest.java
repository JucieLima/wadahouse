package br.com.wadahouse;

import br.com.wadahouse.view.MainWindow;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.accountUiTest",matches="true")
class AccountProfileUiTest {
    @TempDir Path directory;
    private Stage stage;
    @Test void profileSecurityGuardsFailuresAndLayouts() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)){
            var jdbc=context.getBean(JdbcTemplate.class);
            jdbc.update("UPDATE app_user SET must_change_password=0,address='Endereço anterior sem formato definido',emergency_contact='Contato antigo' WHERE username='jucie'");
            fx(()->{stage=new Stage();context.getBean(MainWindow.class).show(stage);fill("login-username","jucie");fill("login-password",TestSupport.PASSWORD);click("login-submit");return null;});
            await(()->find("nav-account")!=null);
            fx(()->{
                assertThat(find("appbar-profile-fallback").isVisible()).isTrue();
                assertThat(find("appbar-profile-photo").isVisible()).isFalse();
                click("appbar-profile");return null;
            });
            await(()->profileMenu()!=null);
            fx(()->{profileMenu().getItems().getFirst().getStyleableNode().fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_RELEASED,0,0,0,0,javafx.scene.input.MouseButton.PRIMARY,1,false,false,false,false,false,false,false,false,false,true,null));return null;});
            awaitLoaded();
            fx(()->{assertThat(find("breadcrumb").getAccessibleText()).isEqualTo("Sistema → Minha Conta");assertThat(find("nav-account").getPseudoClassStates()).contains(javafx.css.PseudoClass.getPseudoClass("current-page"));return null;});
            fx(()->{
                assertThat(((TabPane)find("account-tabs")).getSelectionModel().getSelectedItem().getText()).isEqualTo("Dados pessoais");
                assertThat(input("profile-fullName").getText()).isEqualTo("Juciê Lima");
                assertThat(find("profile-save").isDisabled()).isTrue();
                assertThat(find("account-photo").isVisible()).isFalse();
                assertThat(((Label)find("initials")).getText()).isEqualTo("JL");
                assertThat(((Button)find("account-change-photo")).getText()).isEqualTo("Trocar foto");
                find("account-avatar-button").requestFocus();assertThat(find("account-avatar-button").isFocused()).isTrue();
                assertThat(((Label)find("account-name")).getText()).isEqualTo("Juciê Lima");
                assertThat(find("account-root").lookupAll(".account-legacy")).anyMatch(n->n instanceof Label l&&l.getText().contains("Endereço anterior sem formato definido"));
                fill("profile-email","email inválido");assertThat(find("profile-save").isDisabled()).isTrue();assertThat(find("account-errors").isVisible()).isTrue();
                var date=(DatePicker)find("profile-birthDate");date.getEditor().setText("31/02/1982");date.commitValue();
                return null;
            });
            fx(()->{
                assertThat(((DatePicker)find("profile-birthDate")).getEditor().getText()).isEqualTo("31/02/1982");
                assertThat(find("profile-save").isDisabled()).isTrue();
                fill("profile-email","perfil@example.com");fill("profile-postalCode","590");assertThat(input("profile-postalCode").getText()).contains("_");
                assertThat(find("profile-save").isDisabled()).isTrue();fill("profile-postalCode","59000000");
                fill("profile-street","Rua dos testes");fill("profile-city","Natal");combo("profile-state").setValue("RN");
                ((DatePicker)find("profile-birthDate")).setValue(LocalDate.now().plusDays(1));assertThat(find("profile-save").isDisabled()).isTrue();
                ((DatePicker)find("profile-birthDate")).setValue(LocalDate.of(1982,1,15));
                fill("profile-phone","84999991234");assertThat(input("profile-phone").getText()).isEqualTo("(84) 99999-1234");
                fill("profile-fullName","Perfil atualizado");assertThat(find("profile-save").isDisabled()).isFalse();click("profile-save");return null;
            });awaitLoaded();
            fx(()->{
                assertThat(((Label)find("account-name")).getText()).isEqualTo("Perfil atualizado");
                assertThat(((Label)find("userName")).getText()).contains("Perfil atualizado");
                assertThat(find("account-success").isVisible()).isTrue();assertThat(find("profile-save").isDisabled()).isTrue();return null;
            });
            jdbc.execute("CREATE TRIGGER test_profile_failure BEFORE UPDATE ON app_user WHEN NEW.name='Falha teste' BEGIN SELECT RAISE(ABORT,'test failure'); END");
            fx(()->{fill("profile-fullName","Falha teste");click("profile-save");return null;});awaitLoaded();closeFeedback();
            fx(()->{assertThat(input("profile-fullName").getText()).isEqualTo("Falha teste");assertThat(find("account-errors").isVisible()).isTrue();click("profile-cancel");return null;});awaitLoaded();
            jdbc.execute("DROP TRIGGER test_profile_failure");
            fx(()->{assertThat(input("profile-fullName").getText()).isEqualTo("Perfil atualizado");fill("profile-fullName","Rascunho");((ToggleButton)find("nav-dashboard")).fire();assertThat(dialog()).isNotNull();choice("Continuar editando");assertThat(input("profile-fullName").getText()).isEqualTo("Rascunho");return null;});
            fx(()->{((ToggleButton)find("nav-dashboard")).fire();choice("Descartar alterações");assertThat(find("account-root")).isNull();click("nav-account");return null;});awaitLoaded();
            fx(()->{assertThat(input("profile-fullName").getText()).isEqualTo("Perfil atualizado");fill("profile-email","inválido");((ToggleButton)find("nav-dashboard")).fire();choice("Salvar e sair");return null;});closeFeedback();
            fx(()->{
                assertThat(input("profile-email").getText()).isEqualTo("inválido");fill("profile-email","perfil@example.com");
                fill("profile-fullName","Perfil com senha alterada");
                ((TabPane)find("account-tabs")).getSelectionModel().select(1);return null;
            });
            fx(()->{
                fill("current-password",TestSupport.PASSWORD);click("current-password-visibility");
                assertThat(find("current-password-visible").isVisible()).isTrue();
                assertThat(input("current-password-visible").getText()).isEqualTo(TestSupport.PASSWORD);
                fill("new-password","Nova frase de teste 42!");fill("confirm-password","diferente");click("password-submit");return null;
            });closeFeedback();
            fx(()->{assertThat(input("current-password").getText()).isEqualTo(TestSupport.PASSWORD);assertThat(input("new-password").getText()).isEqualTo("Nova frase de teste 42!");
                fill("current-password",TestSupport.PASSWORD);fill("new-password","Nova frase de teste 42!");fill("confirm-password","Nova frase de teste 42!");click("password-submit");return null;
            });awaitLoaded();
            fx(()->{assertThat(((Label)find("password-message")).getText()).contains("sucesso");assertThat(input("current-password-visible").getText()).isEmpty();
                ((TabPane)find("account-tabs")).getSelectionModel().select(0);return null;
            });
            fx(()->{assertThat(input("profile-fullName").getText()).isEqualTo("Perfil com senha alterada");((ToggleButton)find("nav-dashboard")).fire();choice("Salvar e sair");return null;});
            await(()->find("account-root")==null);
            assertThat(jdbc.queryForObject("SELECT name FROM app_user WHERE username='jucie'",String.class)).isEqualTo("Perfil com senha alterada");
            fx(()->{click("nav-account");return null;});awaitLoaded();
            fx(()->{var phone=(br.com.wadahouse.view.PhoneInput)find("phone");phone.setText("+351 912 345 678");assertThat(input("profile-phone-other").getText()).isEqualTo("+351 912 345 678");phone.setText("84999991234");return null;});
            Path sample=directory.resolve("avatar.png");
            var sampleImage=new java.awt.image.BufferedImage(100,140,java.awt.image.BufferedImage.TYPE_INT_RGB);
            var g=sampleImage.createGraphics();g.setColor(new java.awt.Color(0,106,101));g.fillRect(0,0,100,140);g.dispose();
            javax.imageio.ImageIO.write(sampleImage,"png",sample.toFile());
            var profiles=context.getBean(br.com.wadahouse.service.AccountProfileService.class);
            profiles.savePhoto(profiles.sessionStamp(),0,sample);
            fx(()->{fill("profile-fullName","Rascunho para recarregar");click("profile-cancel");return null;});awaitLoaded();
            fx(()->{assertThat(find("account-photo").isVisible()).isTrue();assertThat(find("initials").isVisible()).isFalse();return null;});
            fx(()->{fill("profile-fullName","Perfil com foto");click("profile-save");return null;});awaitLoaded();
            await(()->find("appbar-profile-photo").isVisible());
            fx(()->{
                var image=(javafx.scene.image.ImageView)find("appbar-profile-photo");
                assertThat(image.getImage().isError()).isFalse();assertThat(image.isPreserveRatio()).isTrue();
                assertThat(image.getClip()).isInstanceOf(javafx.scene.shape.Circle.class);
                assertThat(find("appbar-profile-fallback").isVisible()).isFalse();return null;
            });
            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});
                await(()->stage.getScene().getWidth()>size[0]-40&&stage.getScene().getWidth()<=size[0]&&stage.getScene().getHeight()>size[1]-70);
                fx(()->{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                    Node account=find("account-root");double width=account.getBoundsInLocal().getWidth();
                    var profile=find("appbar-profile");var profileBounds=profile.localToScene(profile.getBoundsInLocal());
                    assertThat(profileBounds.getMaxX()).isLessThanOrEqualTo(stage.getScene().getWidth());
                    assertThat(profileBounds.getMinY()).isGreaterThanOrEqualTo(0);
                    profile.requestFocus();assertThat(profile.isFocused()).isTrue();
                    click("appbar-profile");return null;
                });
                await(()->profileMenu()!=null);
                fx(()->{
                    var profile=find("appbar-profile");var bounds=profile.localToScreen(profile.getBoundsInLocal());var menu=profileMenu();
                    var screen=Screen.getScreensForRectangle(bounds.getMinX(),bounds.getMinY(),bounds.getWidth(),bounds.getHeight()).stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
                    if(bounds.getMaxX()<=screen.getMaxX())assertThat(menu.getX()+menu.getWidth()).isCloseTo(bounds.getMaxX(),within(2.0));
                    else assertThat(menu.getX()+menu.getWidth()).isLessThanOrEqualTo(screen.getMaxX()+16);
                    assertThat(menu.getY()).isGreaterThanOrEqualTo(bounds.getMaxY());
                    menu.getItems().getFirst().getStyleableNode().fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.ESCAPE,false,false,false,false));
                    assertThat(menu.isShowing()).isFalse();
                    Node account=find("account-root");double width=account.getBoundsInLocal().getWidth();
                    assertThat(width).isGreaterThan(700);
                    for(Node n:account.lookupAll(".text-field")){
                        if(n.isVisible()) {var b=account.sceneToLocal(n.localToScene(n.getBoundsInLocal()));assertThat(b.getMaxX()).isLessThanOrEqualTo(width+1);assertThat(b.getMinX()).isGreaterThanOrEqualTo(0);}
                    }
                    for(String id:List.of("account-name","account-avatar-button","account-change-photo")){
                        var b=account.sceneToLocal(find(id).localToScene(find(id).getBoundsInLocal()));
                        assertThat(b.getMaxX()).isLessThanOrEqualTo(width+1);assertThat(b.getMinX()).isGreaterThanOrEqualTo(0);
                    }
                    screenshot("profile-"+size[0]+"x"+size[1]);
                    ScrollPane scroll=null;
                    for(Node parent=account.getParent();parent!=null;parent=parent.getParent())if(parent instanceof ScrollPane pane){scroll=pane;break;}
                    assertThat(scroll).isNotNull();scroll.setVvalue(1);stage.getScene().getRoot().layout();
                    var viewport=scroll.lookup(".viewport");
                    var saveBounds=find("profile-save").localToScene(find("profile-save").getBoundsInLocal());
                    var viewportBounds=viewport.localToScene(viewport.getBoundsInLocal());
                    assertThat(viewportBounds.contains(saveBounds)).isTrue();
                    scroll.setVvalue(0);return null;
                });
            }
            fx(()->{((TabPane)find("account-tabs")).getSelectionModel().select(1);return null;});
            fx(()->{screenshot("profile-security");fill("current-password","rascunho");click("logout");assertThat(dialog().lookupButton(dialog().getButtonTypes().stream().filter(t->t.getText().equals("Salvar e sair")).findFirst().orElseThrow()).isDisabled()).isTrue();choice("Continuar editando");click("password-clear");((TabPane)find("account-tabs")).getSelectionModel().select(0);return null;});
            fx(()->{fill("profile-fullName","Não salvo");stage.fireEvent(new WindowEvent(stage,WindowEvent.WINDOW_CLOSE_REQUEST));choice("Continuar editando");assertThat(stage.isShowing()).isTrue();
                stage.fireEvent(new WindowEvent(stage,WindowEvent.WINDOW_CLOSE_REQUEST));choice("Descartar alterações");assertThat(stage.isShowing()).isFalse();return null;
            });
        }finally{fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w instanceof Stage s)s.hide();return null;});Platform.exit();}
    }
    private Node find(String id){return stage.getScene().lookup("#"+id);}
    private ContextMenu profileMenu(){return Window.getWindows().stream().filter(w->w instanceof ContextMenu menu&&menu.isShowing()&&"profile-menu".equals(menu.getId())).map(w->(ContextMenu)w).findFirst().orElse(null);}
    private TextInputControl input(String id){return (TextInputControl)find(id);}
    private void fill(String id,String text){input(id).setText(text);}
    private void click(String id){((ButtonBase)find(id)).fire();}
    @SuppressWarnings("unchecked") private ComboBox<String> combo(String id){return (ComboBox<String>)find(id);}
    private DialogPane dialog(){return Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()).map(w->w.getScene().getRoot()).filter(n->n instanceof DialogPane&&"account-unsaved-dialog".equals(n.getId())).map(n->(DialogPane)n).findFirst().orElse(null);}
    private void choice(String text){var pane=dialog();assertThat(pane).isNotNull();((Button)pane.lookupButton(pane.getButtonTypes().stream().filter(t->t.getText().equals(text)).findFirst().orElseThrow())).fire();}
    private void awaitLoaded()throws Exception{await(()->find("account-tabs")!=null&&!find("account-tabs").isDisabled());}
    private void closeFeedback()throws Exception{fx(()->{for(Window w:List.copyOf(Window.getWindows()))if(w!=stage&&w.isShowing()&&w.getScene().getRoot() instanceof DialogPane p&&"user-feedback".equals(p.getId()))((Button)p.lookupButton(ButtonType.OK)).fire();return null;});}
    private void await(BooleanSupplier check)throws Exception{long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(!fx(check::getAsBoolean)){if(System.nanoTime()>deadline)throw new AssertionError("Tempo excedido na interface de perfil");Thread.sleep(50);}}
    private <T>T fx(Callable<T> call)throws Exception{var task=new FutureTask<>(call);Platform.runLater(task);return task.get(25,TimeUnit.SECONDS);}
    private void screenshot(String name)throws Exception{
        var image=stage.getScene().getRoot().snapshot(null,null);var out=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var pixels=image.getPixelReader();for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,pixels.getArgb(x,y));
        Path path=Path.of("target","account-profile",name+".png");Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(out,"png",path.toFile());
    }
}
