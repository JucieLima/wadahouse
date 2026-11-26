package br.com.wadahouse.view;

import java.io.IOException;
import javafx.beans.property.*;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

/** Máscaras brasileiras declaradas no FXML, com alternativa para formatos legados/internacionais. */
public final class PhoneInput extends VBox {
    @FXML private ComboBox<String> format;
    @FXML private MaskedTextField mobile,landline;
    @FXML private TextField other;
    private final StringProperty text=new SimpleStringProperty("");
    private boolean filling;
    public PhoneInput(){
        FXMLLoader loader=new FXMLLoader(getClass().getResource("/fxml/components/phone-input.fxml"));loader.setRoot(this);loader.setController(this);
        try{loader.load();}catch(IOException ex){throw new IllegalStateException("Não foi possível abrir o campo de telefone.",ex);}
        format.getItems().setAll("Celular brasileiro","Fixo brasileiro","Outro formato / internacional");
        format.getSelectionModel().select(0);
        format.valueProperty().addListener((o,a,b)->{
            if(!filling){
                String old=getText(),digits=old.replaceAll("\\D","");
                int capacity=format.getSelectionModel().getSelectedIndex()==0?11:format.getSelectionModel().getSelectedIndex()==1?10:30;
                if(digits.length()>capacity){
                    filling=true;format.setValue(a);filling=false;
                    UserFeedback.information(this,"O telefone não cabe no formato escolhido. O número foi mantido; ajuste-o antes de trocar o formato.");
                }else{
                    filling=true;active().setText(active()==other?old:digits);filling=false;
                }
            }
            showFormat();publish();
        });
        for(var field:new TextField[]{mobile,landline,other})field.textProperty().addListener((o,a,b)->publish());
        showFormat();
    }
    private TextField active(){return switch(format.getSelectionModel().getSelectedIndex()){case 1 -> landline;case 2 -> other;default -> mobile;};}
    private void showFormat(){for(var field:new TextField[]{mobile,landline,other}){field.setVisible(field==active());field.setManaged(field.isVisible());}}
    private void publish(){if(!filling)text.set(active().getText());}
    public String getText(){return text.get();}
    public ReadOnlyStringProperty textProperty(){return text;}
    public void setText(String raw){
        String value=raw==null?"":raw;String digits=value.replaceAll("\\D","");
        int mode=value.isEmpty()||digits.length()==11?0:digits.length()==10?1:2;
        if(!value.matches("[()0-9 .-]*"))mode=2;
        filling=true;format.getSelectionModel().select(mode);mobile.clear();landline.clear();other.clear();
        active().setText(mode==2?value:digits);filling=false;showFormat();publish();
    }
    public String getInputId(){return mobile.getId();}
    public void setInputId(String id){mobile.setId(id);landline.setId(id+"-landline");other.setId(id+"-other");format.setId(id+"-format");}
    public void focusInput(){active().requestFocus();}
}
