package br.com.wadahouse.view;

import br.com.wadahouse.controller.TrainingClassController;
import br.com.wadahouse.service.*;
import javafx.scene.layout.VBox;
import org.springframework.stereotype.Component;

@Component
public class TrainingClassView {
    private final TrainingClassService service;
    private final AuthorizationService authorization;
    private final SessionService session;
    public TrainingClassView(TrainingClassService service,AuthorizationService authorization,SessionService session){this.service=service;this.authorization=authorization;this.session=session;}
    public VBox create(){return FxmlViews.load("/fxml/training-classes.fxml",new TrainingClassController(service,authorization,session));}
}
