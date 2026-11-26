package br.com.wadahouse.view;

import java.io.IOException;
import javafx.fxml.FXMLLoader;
import javafx.scene.layout.Region;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class StudentView {
    private final ApplicationContext context;

    public StudentView(ApplicationContext context) { this.context = context; }

    public Region create() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/students.fxml"));
        loader.setControllerFactory(context::getBean);
        try {
            return loader.load();
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível carregar a tela de alunos.", exception);
        }
    }
}
