package br.com.wadahouse.view;

import br.com.wadahouse.controller.StudentTerminalController;
import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.*;
import javafx.collections.ListChangeListener;
import javafx.scene.Scene;
import javafx.stage.*;
import org.springframework.stereotype.Component;
import jakarta.annotation.PreDestroy;

@Component
public final class StudentTerminalWindow {
    private final BiometricAttendanceMonitor monitor;
    private final AuthorizationService auth;
    private Stage stage;
    private StudentTerminalController controller;
    private final ListChangeListener<Screen> screens=change->place();
    public StudentTerminalWindow(BiometricAttendanceMonitor monitor,AuthorizationService auth){this.monitor=monitor;this.auth=auth;}
    public void show(){
        auth.require(Permission.MANAGE_BIOMETRICS);auth.require(Permission.RECORD_ATTENDANCE);
        if(stage!=null){stage.show();stage.setIconified(false);stage.toFront();return;}
        controller=new StudentTerminalController(monitor);
        var root=FxmlViews.<javafx.scene.control.ScrollPane>load("/fxml/student-terminal.fxml",controller);
        stage=new Stage();stage.setTitle("WadaHouse | Terminal do aluno");stage.setMinWidth(640);stage.setMinHeight(480);
        var scene=new Scene(root,960,700);scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());stage.setScene(scene);
        stage.setOnCloseRequest(e->{Screen.getScreens().removeListener(screens);controller.dispose();stage=null;});
        Screen.getScreens().addListener(screens);stage.show();place();
    }
    private void place(){
        if(stage==null)return;
        var primary=Screen.getPrimary().getVisualBounds();var all=Screen.getScreens().stream().map(Screen::getVisualBounds).toList();
        var target=TerminalScreenPlacement.target(all,primary);
        stage.setMaximized(false);stage.setWidth(Math.min(960,target.getWidth()));stage.setHeight(Math.min(700,target.getHeight()));
        stage.setX(target.getMinX()+(target.getWidth()-stage.getWidth())/2);stage.setY(target.getMinY()+(target.getHeight()-stage.getHeight())/2);
        if(all.size()>1)stage.setMaximized(true);
    }
    @PreDestroy public void close(){
        Runnable close=()->{if(stage!=null){Screen.getScreens().removeListener(screens);controller.dispose();stage.close();stage=null;}};
        if(javafx.application.Platform.isFxApplicationThread())close.run();
        else try{javafx.application.Platform.runLater(close);}catch(IllegalStateException noToolkit){/* no window was opened */}
    }
}
