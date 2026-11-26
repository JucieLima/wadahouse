package br.com.wadahouse.view;
import br.com.wadahouse.controller.BiometricMonitorController;
import br.com.wadahouse.service.*;
import javafx.scene.control.ScrollPane;
public final class BiometricMonitorView {
    private BiometricMonitorView(){}
    public record Page(ScrollPane root,BiometricMonitorController controller){}
    public static Page create(BiometricAttendanceMonitor monitor,ClassAttendanceService attendance,SessionService session,AuthorizationService auth,Runnable back){
        var controller=new BiometricMonitorController(monitor,attendance,session,auth,back);
        return new Page(FxmlViews.load("/fxml/biometric-monitor.fxml",controller),controller);
    }
}
