package br.com.wadahouse.view;

import java.io.IOException;
import javafx.beans.property.StringProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;

/** Componente FXML reutilizável; os textos visível e protegido compartilham o valor. */
public final class PasswordInput extends HBox {
    @FXML private PasswordField concealed;
    @FXML private TextField revealed;
    @FXML private ToggleButton visibility;
    public PasswordInput() {
        FXMLLoader loader=new FXMLLoader(getClass().getResource("/fxml/components/password-input.fxml"));
        loader.setRoot(this);loader.setController(this);
        try {loader.load();}catch(IOException ex){throw new IllegalStateException("Não foi possível abrir o campo de senha.",ex);}
        revealed.textProperty().bindBidirectional(concealed.textProperty());
        concealed.visibleProperty().bind(visibility.selectedProperty().not());concealed.managedProperty().bind(concealed.visibleProperty());
        revealed.visibleProperty().bind(visibility.selectedProperty());revealed.managedProperty().bind(revealed.visibleProperty());
    }
    public String getText(){return concealed.getText();}
    public void setText(String text){concealed.setText(text);}
    public StringProperty textProperty(){return concealed.textProperty();}
    public void clear(){concealed.clear();visibility.setSelected(false);visibility.setText("Mostrar");}
    public String getInputId(){return concealed.getId();}
    public void setInputId(String id){concealed.setId(id);revealed.setId(id+"-visible");visibility.setId(id+"-visibility");}
    public String getPromptText(){return concealed.getPromptText();}
    public void setPromptText(String text){concealed.setPromptText(text);revealed.setPromptText(text);concealed.setAccessibleText(text);revealed.setAccessibleText(text);}
    @FXML private void toggleVisibility(){visibility.setText(visibility.isSelected()?"Ocultar":"Mostrar");var field=visibility.isSelected()?revealed:concealed;field.requestFocus();field.positionCaret(field.getLength());}
}
