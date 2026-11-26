package br.com.wadahouse.view;
import br.com.wadahouse.controller.TrainingSessionController;
import br.com.wadahouse.service.*;
import javafx.scene.layout.VBox;
import org.springframework.stereotype.Component;
@Component
public class TrainingSessionView {
    private final TrainingSessionService sessions;
    private final ClassAttendanceService attendance;
    private final AuthorizationService auth;
    private final SessionService identity;
    public TrainingSessionView(TrainingSessionService sessions,ClassAttendanceService attendance,AuthorizationService auth,SessionService identity){this.sessions=sessions;this.attendance=attendance;this.auth=auth;this.identity=identity;}
    public VBox createFor(long id,Runnable monitor){var controller=new TrainingSessionController(sessions,attendance,auth,identity);controller.setInitialSession(id);var root=FxmlViews.<VBox>load("/fxml/training-sessions.fxml",controller);controller.setMonitorAction(monitor);return root;}
    public VBox create(){return create(null);}
    public VBox create(Runnable openMonitor){var controller=new TrainingSessionController(sessions,attendance,auth,identity);var root=FxmlViews.<VBox>load("/fxml/training-sessions.fxml",controller);controller.setMonitorAction(openMonitor);return root;}
}
