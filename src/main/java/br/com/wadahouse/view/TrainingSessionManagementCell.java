package br.com.wadahouse.view;

import br.com.wadahouse.service.TrainingSessionService.Listed;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableCell;
import javafx.scene.control.Tooltip;

/** Recycled table cells always act on their current item, independently of selection. */
public final class TrainingSessionManagementCell extends TableCell<Listed,Listed> {
    private final Consumer<Listed> open;
    @FXML private Button manage;
    public TrainingSessionManagementCell(Consumer<Listed> open) {
        this.open=open;
        FxmlViews.load("/fxml/components/session-management-cell.fxml",this);
    }
    @FXML private void openManagement(){if(!isEmpty() && getItem()!=null)open.accept(getItem());}
    @Override protected void updateItem(Listed lesson,boolean empty) {
        super.updateItem(lesson,empty);
        setText(null);
        setGraphic(empty || lesson==null?null:manage);
        Tooltip tooltip = new Tooltip("Gerenciar aula");
        manage.setTooltip(tooltip);
        manage.setId(empty || lesson==null?null:"lesson-manage-"+lesson.session().id());
        manage.setAccessibleText(empty || lesson==null?"Gerenciar aula":"Gerenciar "+lesson.className()+" em "+lesson.session().date()+" "+lesson.session().start());
    }
}
