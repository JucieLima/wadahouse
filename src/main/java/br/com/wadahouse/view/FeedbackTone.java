package br.com.wadahouse.view;
import br.com.wadahouse.service.ClassAttendanceService.BiometricStatus;
import javafx.scene.Node;
/** Visual classification of an existing result, without changing capture or attendance decisions. */
public final class FeedbackTone {
    private FeedbackTone() { }
    public static void apply(Node node,String tone){node.getStyleClass().removeAll("status-success","status-error","status-warning","status-info");node.getStyleClass().add("status-"+tone);}
    public static String of(BiometricStatus status){return switch(status){case RECORDED,ALREADY_PRESENT->"success";case AMBIGUOUS,UNASSOCIATED,NO_LESSON->"warning";default->"error";};}
}
