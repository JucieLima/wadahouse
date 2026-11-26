package br.com.wadahouse.view;

import br.com.wadahouse.controller.StudentBiometricController;
import java.util.function.Consumer;
import javafx.scene.layout.VBox;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class StudentBiometricView {
    public record Section(VBox root,StudentBiometricController controller) { }
    private final ApplicationContext context;
    public StudentBiometricView(ApplicationContext context){this.context=context;}
    public Section create(Consumer<Boolean> lock){
        var controller=context.getBean(StudentBiometricController.class);controller.setLockStudentControls(lock);
        return new Section(FxmlViews.load("/fxml/student-biometrics.fxml",controller),controller);
    }
}
