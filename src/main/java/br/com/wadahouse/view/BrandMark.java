package br.com.wadahouse.view;

import java.io.IOException;
import javafx.fxml.*;
import javafx.scene.image.*;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.javafx.FontIcon;

/** FXML brand slot: the legacy glyph is preserved and the saved academy image is never cropped. */
public final class BrandMark extends StackPane {
    static java.util.function.Consumer<BrandMark> registration;
    @FXML private FontIcon original;
    @FXML private ImageView customLogo;
    private Image savedLogo;
    private double originalExtent=38,themeExtent=38;
    private VisualTheme showing=VisualTheme.ORIGINAL;
    public double getOriginalExtent(){return originalExtent;}
    public void setOriginalExtent(double value){originalExtent=value;render(showing,savedLogo);}
    public double getThemeExtent(){return themeExtent;}
    public void setThemeExtent(double value){themeExtent=value;render(showing,savedLogo);}
    public BrandMark(){
        var loader=new FXMLLoader(getClass().getResource("/fxml/components/brand-mark.fxml"));loader.setRoot(this);loader.setController(this);
        try{loader.load();}catch(IOException failure){throw new IllegalStateException("Não foi possível carregar a marca.",failure);}
        customLogo.fitWidthProperty().bind(widthProperty());customLogo.fitHeightProperty().bind(heightProperty());
        if(registration==null)render(VisualTheme.ORIGINAL,null);else registration.accept(this);
    }
    public void setIconLiteral(String icon){original.setIconLiteral(icon);}
    public String getIconLiteral(){return original.getIconLiteral();}
    public void setIconSize(int size){original.setIconSize(size);}
    public int getIconSize(){return original.getIconSize();}
    void render(VisualTheme theme,Image logo){
        showing=theme;savedLogo=logo;boolean customized=logo!=null;
        double extent=customized?themeExtent:originalExtent;
        setMinSize(extent,extent);setPrefSize(extent,extent);setMaxSize(extent,extent);setVisible(extent>0);setManaged(extent>0);
        customLogo.setImage(logo);original.setVisible(!customized);original.setManaged(!customized);customLogo.setVisible(customized);customLogo.setManaged(customized);
        pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("custom-logo"),customized);
        pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("default-logo"),!customized);
        setAccessibleText(customized?"Logotipo da academia":"Símbolo WadaHouse");
    }
}
