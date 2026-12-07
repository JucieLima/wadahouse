package br.com.wadahouse.view;
import java.nio.file.*;
import javafx.application.Application;
import javafx.scene.*;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
/** Build-only: renders the existing official FXML glyph, without inventing artwork. */
public class PackagingIcon {
 public static class Renderer extends Application {
 public void start(Stage unused)throws Exception{
  var mark=new BrandMark();mark.setOriginalExtent(256);mark.setIconSize(192);mark.render(VisualTheme.ORIGINAL,null);
  var canvas=new StackPane(mark);canvas.getStyleClass().addAll("theme-original","window-brand-canvas");
  canvas.getStylesheets().addAll(getClass().getResource("/css/base.css").toExternalForm(),getClass().getResource(VisualTheme.ORIGINAL.stylesheet()).toExternalForm());
  new Scene(canvas,256,256);canvas.applyCss();canvas.layout();var params=new SnapshotParameters();params.setFill(javafx.scene.paint.Color.TRANSPARENT);
  var pixels=canvas.snapshot(params,null);var bitmap=new java.awt.image.BufferedImage(256,256,java.awt.image.BufferedImage.TYPE_INT_ARGB);
  for(int y=0;y<256;y++)for(int x=0;x<256;x++)bitmap.setRGB(x,y,pixels.getPixelReader().getArgb(x,y));
  javax.imageio.ImageIO.write(bitmap,"png",Path.of(getParameters().getRaw().getFirst()).toFile());javafx.application.Platform.exit();
 }
 }
 public static void main(String[] args){Application.launch(Renderer.class,args);}
}
