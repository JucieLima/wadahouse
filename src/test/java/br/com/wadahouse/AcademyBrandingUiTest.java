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
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.brandingUiTest",matches="true")
class AcademyBrandingUiTest {
    @TempDir Path directory;
    Stage stage;
    AcademySettingsView.Page page;
    @Test void savedLogoDrivesAllWindowsAndLoginWhileDraftsFailuresAndRemovalAreSafe() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(15,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);var themes=context.getBean(ThemeManager.class);var jdbc=context.getBean(JdbcTemplate.class);
            service.save(service.sessionStamp(),0,AcademySettingsServiceTest.data(Map.of()),null);
            fx(()->{
                var loader=new FXMLLoader(MainWindow.class.getResource("/fxml/main-window.fxml"));loader.setControllerFactory(context::getBean);Parent shell=loader.load();
                page=AcademySettingsView.create(service,context.getBean(BiometricDeviceManager.class),context.getBean(AuthorizationService.class),context.getBean(BiometricKeyService.class));
                ((StackPane)loader.getNamespace().get("content")).getChildren().setAll(page.root());
                stage=new Stage();stage.setScene(new Scene(shell,1366,768));stage.show();return null;
            });idle();
            for(var identity:VisualTheme.values()){
                fx(()->{themes.apply(identity);assertBrand(false);return null;});
            }
            var file=directory.resolve("academy-brand.png");var bitmap=new java.awt.image.BufferedImage(240,120,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var graphics=bitmap.createGraphics();graphics.setColor(java.awt.Color.ORANGE);graphics.fillRect(0,0,240,120);graphics.dispose();javax.imageio.ImageIO.write(bitmap,"png",file.toFile());
            fx(()->{page.controller().selectLogo(file);return null;});idle();
            fx(()->{assertBrand(false);click("academy-save");return null;});idle();await(()->customMark()!=null);
            fx(()->{assertBrand(true);context.getBean(StudentTerminalWindow.class).show();return null;});
            for(var identity:VisualTheme.values())fx(()->{themes.apply(identity);assertBrand(true);assertAllIcons(true);return null;});
            fx(()->{var alert=new Alert(Alert.AlertType.INFORMATION,"Marca salva",ButtonType.OK);alert.initOwner(stage);alert.show();return null;});
            fx(()->{assertAllIcons(true);for(var window:List.copyOf(Window.getWindows()))if(window.getScene().getRoot() instanceof DialogPane pane)((Button)pane.lookupButton(ButtonType.OK)).fire();return null;});
            jdbc.execute("CREATE TRIGGER reject_brand_ui BEFORE UPDATE ON academy_settings BEGIN SELECT RAISE(ABORT,'branding failure'); END");
            fx(()->{click("academy-remove-logo");assertBrand(true);click("academy-save");return null;});idle();
            fx(()->{assertBrand(true);for(var window:List.copyOf(Window.getWindows()))if(window.getScene().getRoot() instanceof DialogPane pane)((Button)pane.lookupButton(ButtonType.OK)).fire();return null;});
            jdbc.execute("DROP TRIGGER reject_brand_ui");
            fx(()->{click("academy-save");return null;});idle();await(()->customMark()==null);
            for(var identity:VisualTheme.values())fx(()->{themes.apply(identity);assertBrand(false);assertAllIcons(false);return null;});
            fx(()->{page.controller().selectLogo(file);return null;});idle();
            fx(()->{assertBrand(false);click("academy-save");return null;});idle();await(()->customMark()!=null);
            fx(()->{context.getBean(StudentTerminalWindow.class).close();context.getBean(MainWindow.class).show(stage);assertBrand(true);return null;});
            assertThat(service.applicationLogo().image()).isNotNull();assertThatThrownBy(service::institutionalIdentity).isInstanceOf(IllegalStateException.class);
            fx(()->{stage.close();return null;});
        }
        try(var restored=TestSupport.start(directory)){
            fx(()->{stage=new Stage();restored.getBean(MainWindow.class).show(stage);assertBrand(true);return null;});
            for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});Thread.sleep(150);
                fx(()->{stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();var logo=customMark();assertThat(logo.isPreserveRatio()).isTrue();assertThat(logo.getViewport()).isNull();var bounds=logo.localToScene(logo.getBoundsInLocal());assertThat(bounds.getMinX()).isGreaterThanOrEqualTo(0);assertThat(bounds.getMaxX()).isLessThanOrEqualTo(stage.getScene().getWidth());if(size[0]==1366)snapshot();return null;});
            }
            fx(()->{stage.close();return null;});
        }finally{Platform.exit();}
    }
    ImageView customMark(){return stage.getScene().getRoot().lookupAll("BrandMark").stream().flatMap(n->n.lookupAll("ImageView").stream()).filter(n->n instanceof ImageView image&&image.isVisible()&&image.getImage()!=null).map(n->(ImageView)n).findFirst().orElse(null);}
    void assertBrand(boolean custom){stage.getScene().getRoot().applyCss();assertThat(customMark()!=null).isEqualTo(custom);assertThat(stage.getIcons()).hasSize(1);if(custom){assertCustomIcon(stage);assertThat(customMark().isPreserveRatio()).isTrue();}else assertIconColor(stage);}
    void assertAllIcons(boolean custom){for(var window:Window.getWindows())if(window instanceof Stage other&&other.isShowing()){assertThat(other.getIcons()).hasSize(1);if(custom)assertCustomIcon(other);else assertIconColor(other);}}
    void assertCustomIcon(Stage window){
        var icon=window.getIcons().getFirst();assertThat(icon.getWidth()).isEqualTo(64);assertThat(icon.getHeight()).isEqualTo(64);
        var logo=customMark().getImage();assertColor(icon.getPixelReader().getColor(32,32),logo.getPixelReader().getColor((int)logo.getWidth()/2,(int)logo.getHeight()/2));
        assertThat(icon.getPixelReader().getColor(32,4).getOpacity()).isZero();
        WindowsWindowIconAssertions.assertNativeColor(window,icon.getPixelReader().getColor(32,32));
    }
    void assertIconColor(Stage window){Color expected=ThemeManager.current().theme()==VisualTheme.ORIGINAL?Color.web("#1E827C"):Color.web("#F20519");assertColor(window.getIcons().getFirst().getPixelReader().getColor(4,32),expected);WindowsWindowIconAssertions.assertNativeColor(window,expected,2,16);}
    void assertColor(Color actual,Color expected){
        // Native snapshot antialiasing can round a channel by one level.
        assertThat(actual.getRed()).isCloseTo(expected.getRed(),within(2.0/255));assertThat(actual.getGreen()).isCloseTo(expected.getGreen(),within(2.0/255));assertThat(actual.getBlue()).isCloseTo(expected.getBlue(),within(2.0/255));
    }
    void click(String id){((ButtonBase)stage.getScene().lookup("#"+id)).fire();}
    void idle()throws Exception{await(()->!page.root().lookup("#academy-form").isDisabled());}
    void await(BooleanSupplier condition)throws Exception{long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>deadline)throw new AssertionError("A marca não foi atualizada");Thread.sleep(40);}}
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(25,TimeUnit.SECONDS);}
    void snapshot()throws Exception{var image=stage.getScene().getRoot().snapshot(null,null);var result=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);for(int y=0;y<result.getHeight();y++)for(int x=0;x<result.getWidth();x++)result.setRGB(x,y,image.getPixelReader().getArgb(x,y));javax.imageio.ImageIO.write(result,"png",Path.of("target","academy-branding-login.png").toFile());}
}
