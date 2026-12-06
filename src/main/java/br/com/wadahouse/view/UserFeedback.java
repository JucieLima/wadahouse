package br.com.wadahouse.view;

import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.Region;
import javafx.stage.Modality;

/** Shared Portuguese feedback for validation and operational failures. No business rules live here. */
public final class UserFeedback {
    private UserFeedback() { }
    public static void error(Node owner,String text) { show(owner,Alert.AlertType.ERROR,"Não foi possível concluir",text); }
    public static void information(Node owner,String text) { show(owner,Alert.AlertType.INFORMATION,"Atenção",text); }
    private static void show(Node owner,Alert.AlertType type,String title,String text) {
        if(owner==null || owner.getScene()==null || owner.getScene().getWindow()==null || !owner.getScene().getWindow().isShowing()) return;
        br.com.wadahouse.view.AppDialog alert=new br.com.wadahouse.view.AppDialog(type,text,ButtonType.OK); alert.setTitle(title);alert.setHeaderText(title);
        alert.initOwner(owner.getScene().getWindow());alert.initModality(Modality.WINDOW_MODAL);
        alert.getDialogPane().setId("user-feedback");alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);alert.show();
    }
    public static String description(Throwable failure) {
        if(failure instanceof IllegalArgumentException || failure instanceof IllegalStateException || failure instanceof SecurityException)
            return failure.getMessage()==null?"Confira os dados informados e tente novamente.":failure.getMessage();
        return "Não foi possível concluir a operação. Confira os dados e tente novamente.";
    }
}
