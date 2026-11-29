package br.com.wadahouse.controller;
import br.com.wadahouse.model.ClassAttendance;
import br.com.wadahouse.view.FxmlViews;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.control.RadioButton;
import javafx.scene.layout.HBox;
final class PresenceControls {
    @FXML private RadioButton present,absent;
    final HBox node;
    private final Consumer<ClassAttendance.Status> change;
    PresenceControls(ClassAttendance.Status status,Consumer<ClassAttendance.Status> change){this.change=change;node=FxmlViews.load("/fxml/components/presence-controls.fxml",this);present.setSelected(status==ClassAttendance.Status.PRESENT);absent.setSelected(status==ClassAttendance.Status.ABSENT);}
    @FXML private void presentAction(){change.accept(ClassAttendance.Status.PRESENT);}
    @FXML private void absentAction(){change.accept(ClassAttendance.Status.ABSENT);}
}
