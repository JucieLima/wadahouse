package br.com.wadahouse;

import br.com.wadahouse.view.*;
import br.com.wadahouse.service.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.themeUiTest",matches="true")
class ThemeUiTest {
    @TempDir Path directory;
    Stage stage;
    final Map<br.com.wadahouse.model.Belt,javafx.scene.paint.Paint> beltColors=new EnumMap<>(br.com.wadahouse.model.Belt.class);
    @Test void changesEveryWindowWithoutDiscardingDraftsAndPersistsAcrossRestart() throws Exception {
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(15,TimeUnit.SECONDS);
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);
            for(var belt:br.com.wadahouse.model.Belt.values())context.getBean(StudentService.class).save(new br.com.wadahouse.model.Student(null,"Aluno de teste "+belt.name(),"","",null,belt,null,true));
            var themes=context.getBean(ThemeManager.class);
            fx(()->{stage=new Stage();context.getBean(MainWindow.class).show(stage);return null;});
            fx(()->{assertThat(themes.theme()).isEqualTo(VisualTheme.KIMURA_WADA);assertLogo("login-brand-mark",false);input("login-username").setText("jucie");input("login-password").setText(TestSupport.PASSWORD);click("login-submit");return null;});
            await(()->node("nav-dashboard")!=null);await(()->node("dashboard-root")!=null&&!node("dashboard-root").isDisabled());
            fx(()->{css();assertBackground(".sidebar","#0D0D0D");assertLogo("shell-brand-mark",false);click("nav-settings");return null;});
            await(()->node("academy-form")!=null&&!node("academy-form").isDisabled());
            Parent root=fx(()->stage.getScene().getRoot());
            fx(()->{input("academy-name").setText("Rascunho institucional preservado");choose(VisualTheme.ORIGINAL);return null;});
            await(()->themes.theme()==VisualTheme.ORIGINAL&&!node("academy-theme").isDisabled());
            fx(()->{css();assertThat(stage.getScene().getRoot()).isSameAs(root);assertThat(input("academy-name").getText()).isEqualTo("Rascunho institucional preservado");assertBackground(".sidebar","#142238");assertLogo("shell-brand-mark",false);return null;});
            assertThat(new AppearancePreferences(directory).read()).isEqualTo(VisualTheme.ORIGINAL);
            fx(()->{choose(VisualTheme.KIMURA_WADA);return null;});await(()->themes.theme()==VisualTheme.KIMURA_WADA&&!node("academy-theme").isDisabled());
            fx(()->{assertThat(input("academy-name").getText()).isEqualTo("Rascunho institucional preservado");input("academy-name").clear();click("nav-dashboard");return null;});
            await(()->node("dashboard-root")!=null&&!node("dashboard-root").isDisabled());
            // Both identities use the same pages; changing a token sheet never recreates a controller.
            for(var identity:VisualTheme.values()){
                await(()->stage.getScene().lookup(".dashboard-belt-blue")!=null);
                fx(()->{themes.apply(identity);return null;});
                for(int[] size:List.of(new int[]{1366,768},new int[]{1680,900},new int[]{1920,1080})){
                    fx(()->{stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});Thread.sleep(150);
                    fx(()->{css();assertBackground(".sidebar",identity==VisualTheme.ORIGINAL?"#142238":"#0D0D0D");
                        assertBelts();assertDashboardFinish();var content=node("dashboard-root");assertThat(content.getBoundsInLocal().getWidth()).isLessThanOrEqualTo(stage.getScene().getWidth()-225);
                        if(size[0]==1366)snapshot("theme-"+identity.name().toLowerCase()+"-dashboard.png");return null;});
                }
                for(String navigation:List.of("nav-students","nav-classes","nav-sessions","nav-account","nav-users","nav-settings")){
                    fx(()->{click(navigation);return null;});Thread.sleep(150);
                    await(()->!busy());fx(()->{css();assertSharedDimensions();assertThat(stage.getScene().getRoot().getStyleClass()).contains(identity==VisualTheme.KIMURA_WADA?"theme-kimura":"theme-original");if(navigation.equals("nav-students"))assertSelection(identity);
                        if(navigation.equals("nav-account")){
                            var icon=(org.kordamp.ikonli.javafx.FontIcon)stage.getScene().lookup(".account-cover-icon");
                            assertThat(icon.getIconColor()).isEqualTo(Color.web(identity==VisualTheme.KIMURA_WADA?"#FFFFFF":"#47918c"));
                        }
                        if(navigation.equals("nav-settings"))assertPopupContrast(identity);
                        return null;});
                }
                fx(()->{click("appbar-profile");return null;});
                await(()->Window.getWindows().stream().anyMatch(w->w instanceof ContextMenu&&w.isShowing()));
                fx(()->{for(var window:List.copyOf(Window.getWindows()))if(window instanceof ContextMenu menu&&menu.isShowing()){assertThat(menu.getScene().getRoot().getStyleClass()).contains(identity==VisualTheme.KIMURA_WADA?"theme-kimura":"theme-original");menu.hide();}return null;});
                fx(()->{var alert=new Alert(Alert.AlertType.INFORMATION,"Mensagem de teste",ButtonType.OK);alert.initOwner(stage);alert.show();return null;});
                fx(()->{for(var window:List.copyOf(Window.getWindows()))if(window!=stage&&window.isShowing()&&window.getScene().getRoot() instanceof DialogPane pane){assertThat(pane.getStyleClass()).contains(identity==VisualTheme.KIMURA_WADA?"theme-kimura":"theme-original");((Button)pane.lookupButton(ButtonType.OK)).fire();}return null;});
                fx(()->{context.getBean(StudentTerminalWindow.class).show();return null;});
                fx(()->{var terminal=Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene().lookup("#student-terminal")!=null).findFirst().orElseThrow();assertThat(terminal.getScene().getRoot().getStyleClass()).contains(identity==VisualTheme.KIMURA_WADA?"theme-kimura":"theme-original");var retained=terminal.getScene().getRoot();themes.apply(identity==VisualTheme.KIMURA_WADA?VisualTheme.ORIGINAL:VisualTheme.KIMURA_WADA);assertThat(terminal.getScene().getRoot()).isSameAs(retained);themes.apply(identity);context.getBean(StudentTerminalWindow.class).close();return null;});
                fx(()->{click("nav-dashboard");return null;});await(()->node("dashboard-root")!=null&&!busy());
            }
            fx(()->{click("nav-settings");return null;});await(()->node("academy-form")!=null&&!busy());
            fx(()->{choose(VisualTheme.KIMURA_WADA);return null;});await(()->themes.theme()==VisualTheme.KIMURA_WADA&&!node("academy-theme").isDisabled());
            fx(()->{choose(VisualTheme.ORIGINAL);return null;});await(()->themes.theme()==VisualTheme.ORIGINAL&&!node("academy-theme").isDisabled());
            fx(()->{stage.close();return null;});
        }
        try(var restored=TestSupport.start(directory)){
            assertThat(restored.getBean(ThemeManager.class).theme()).isEqualTo(VisualTheme.ORIGINAL);
            fx(()->{stage=new Stage();restored.getBean(MainWindow.class).show(stage);css();assertLogo("login-brand-mark",false);stage.close();return null;});
        }finally{Platform.exit();}
    }
    void assertDashboardFinish(){
        for(var n:stage.getScene().getRoot().lookupAll(".dashboard-kpi-link")){
            var button=(Button)n;var graphic=(BorderPane)button.getGraphic();
            var caption=(Label)graphic.getLeft();var arrow=graphic.getRight();
            var bounds=button.getBoundsInParent();var cardBounds=button.getParent().getBoundsInParent();
            for(String state:List.of("hover","focused")){
                button.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass(state),true);css();
                assertThat(button.getBorder().getStrokes().getFirst().getTopStroke()).isEqualTo(Color.TRANSPARENT);
                assertThat(button.getBoundsInParent()).isEqualTo(bounds);
                assertThat(button.getParent().getBoundsInParent()).isEqualTo(cardBounds);
                assertThat(caption.isUnderline()).isTrue();
                var a=caption.localToScene(caption.getLayoutBounds());var b=arrow.localToScene(arrow.getLayoutBounds());
                assertThat(a.getCenterY()).isCloseTo(b.getCenterY(),within(1.0));
                assertThat(graphic.getPadding().getLeft()).isEqualTo(state.equals("hover")?5:0);
                button.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass(state),false);css();
            }
        }
    }
    void assertPopupContrast(VisualTheme theme){
        var combo=(ComboBox<?>)node("academy-theme");combo.show();css();
        try{
            var popup=Window.getWindows().stream().filter(w->w instanceof PopupWindow && w.isShowing() && w.getScene().lookup(".list-view")!=null).findFirst().orElseThrow();
            var root=popup.getScene().getRoot();root.applyCss();root.layout();
            var cells=root.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> c&&!c.isEmpty()).map(n->(ListCell<?>)n).toList();
            assertThat(cells).isNotEmpty();
            if(theme==VisualTheme.KIMURA_WADA)for(var cell:cells)for(String state:List.of("hover","selected","focused")){
                var pseudo=javafx.css.PseudoClass.getPseudoClass(state);cell.pseudoClassStateChanged(pseudo,true);root.applyCss();
                assertThat(cell.getTextFill()).isEqualTo(Color.WHITE);
                assertThat(cell.getBackground().getFills().getFirst().getFill()).isEqualTo(Color.web("#A60311"));
                cell.pseudoClassStateChanged(pseudo,false);root.applyCss();
            }
            assertThat(((ListCell<?>)combo.lookup(".list-cell")).getTextFill()).isNotEqualTo(Color.WHITE);
        }finally{combo.hide();}
    }
    void assertSharedDimensions(){
        for(var node:stage.getScene().getRoot().lookupAll(".button"))if(node instanceof Button button && button.getHeight()>0){
            var styles=button.getStyleClass();double expected=40;
            if(styles.contains("compact-button")||styles.contains("table-action")||styles.contains("icon-button")||styles.contains("dashboard-refresh")||styles.contains("dashboard-warning-close"))expected=32;
            else if(styles.contains("breadcrumb-item"))expected=24;
            else if(styles.contains("dashboard-kpi-link"))expected=28;
            else if(styles.contains("shell-profile-button"))expected=38;
            else if(styles.contains("dashboard-shortcut"))expected=66;
            else for(Node parent=button.getParent();parent!=null;parent=parent.getParent())if(parent instanceof TableView<?>){expected=32;break;}
            assertThat(button.getHeight()).as("button "+button.getId()+" "+styles).isCloseTo(expected,within(.81));
        }
        for(String selector:List.of(".text-field",".combo-box-base",".menu-button",".split-menu-button"))
            for(var node:stage.getScene().getRoot().lookupAll(selector))if(node instanceof Region control&&control.getHeight()>0&&!(control.getParent() instanceof ComboBoxBase<?>)&&!(control.getParent() instanceof Spinner<?>))
                assertThat(control.getHeight()).as("control "+control.getId()+" "+selector).isCloseTo(40,within(.81));
    }
    void assertBelts(){
        for(var belt:br.com.wadahouse.model.Belt.values()){
            var swatch=(Region)stage.getScene().lookup(".dashboard-belt-"+belt.name().toLowerCase()+" .dashboard-belt-swatch");assertThat(swatch).isNotNull();var color=swatch.getBackground().getFills().getFirst().getFill();
            if(beltColors.containsKey(belt))assertThat(color).isEqualTo(beltColors.get(belt));else beltColors.put(belt,color);
        }
    }
    void assertSelection(VisualTheme theme){
        var table=(TableView<?>)node("student-table");assertThat(table.getItems()).hasSize(11);table.getSelectionModel().selectFirst();table.requestFocus();css();node("student-search").requestFocus();css();
        for(var n:table.lookupAll(".table-cell"))if(n instanceof TableCell<?,?> cell&&!cell.isEmpty()){
            assertThat(cell.getPadding().getLeft()).isEqualTo(10);
            assertThat(cell.getPadding().getRight()).isEqualTo(10);
        }
        var cell=table.lookupAll(".table-cell").stream().filter(n->n instanceof TableCell<?,?> c&&c.getTableRow()!=null&&c.getTableRow().isSelected()&&c.getText()!=null&&!c.getText().isBlank()).map(n->(TableCell<?,?>)n).findFirst().orElseThrow();
        assertThat(cell.getTextFill()).isEqualTo(theme==VisualTheme.ORIGINAL?Color.WHITE:Color.web("#0D0D0D"));
    }
    boolean busy(){for(String id:List.of("students-root","classes-root","sessions-root","academy-form","account-tabs")){var n=node(id);if(n!=null&&n.isDisabled())return true;}return false;}
    void choose(VisualTheme value){@SuppressWarnings("unchecked") var combo=(ComboBox<VisualTheme>)node("academy-theme");combo.setValue(value);}
    void assertLogo(String id,boolean image){var mark=(BrandMark)node(id);assertThat(mark).isNotNull();assertThat(mark.lookupAll("ImageView").stream().filter(n->n instanceof ImageView v&&v.isVisible()&&v.getImage()!=null)).hasSize(image?1:0);}
    void assertBackground(String selector,String expected){var region=(Region)stage.getScene().lookup(selector);assertThat(region.getBackground().getFills().getFirst().getFill()).isEqualTo(Color.web(expected));}
    void css(){stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();}
    Node node(String id){return stage.getScene().lookup("#"+id);}
    TextInputControl input(String id){return (TextInputControl)node(id);}
    void click(String id){((ButtonBase)node(id)).fire();}
    void await(BooleanSupplier condition)throws Exception{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);while(!fx(condition::getAsBoolean)){if(System.nanoTime()>until)throw new AssertionError("Interface não concluiu a operação");Thread.sleep(40);}}
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<T>(action);Platform.runLater(task);return task.get(25,TimeUnit.SECONDS);}
    void snapshot(String name)throws Exception{var image=stage.getScene().getRoot().snapshot(null,null);var result=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);for(int y=0;y<result.getHeight();y++)for(int x=0;x<result.getWidth();x++)result.setRGB(x,y,image.getPixelReader().getArgb(x,y));javax.imageio.ImageIO.write(result,"png",Path.of("target",name).toFile());}
}
