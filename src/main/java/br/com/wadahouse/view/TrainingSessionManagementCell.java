package br.com.wadahouse.view;

import br.com.wadahouse.service.TrainingSessionService.Listed;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableCell;
import javafx.scene.control.Tooltip;

/** Recycled table cells always act on their current item, independently of selection. */
public final class TrainingSessionManagementCell extends TableCell<Listed,Listed> {
    private final Consumer<Listed> open,replacement;
    private final boolean canReplace;
    @FXML private javafx.scene.layout.HBox actions;
    @FXML private Button replace;
    @FXML private Button manage;
    public TrainingSessionManagementCell(Consumer<Listed> open,Consumer<Listed> replacement,boolean canReplace) {
        this.open=open;this.replacement=replacement;this.canReplace=canReplace;
        FxmlViews.load("/fxml/components/session-management-cell.fxml",this);
    }
    @FXML private void openManagement(){if(!isEmpty() && getItem()!=null)open.accept(getItem());}
    @FXML private void prepareReplacement(){if(!isEmpty() && getItem()!=null)replacement.accept(getItem());}
    @Override protected void updateItem(Listed lesson,boolean empty) {
        super.updateItem(lesson,empty);
        setText(null);
        setGraphic(empty || lesson==null?null:actions);
        Tooltip tooltip = new Tooltip("Gerenciar frequência da aula");
        manage.setTooltip(tooltip);replace.setVisible(canReplace);replace.setManaged(canReplace);replace.setDisable(lesson==null || lesson.session().status()!=br.com.wadahouse.model.TrainingSession.Status.CANCELLED);replace.setId(lesson==null?null:"lesson-replace-"+lesson.session().id());
        manage.setId(empty || lesson==null?null:"lesson-manage-"+lesson.session().id());
        manage.setAccessibleText(empty || lesson==null?"Gerenciar aula":"Gerenciar "+lesson.className()+" em "+lesson.session().date()+" "+lesson.session().start());
    }
}
