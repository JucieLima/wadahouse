package br.com.wadahouse.view;
import javafx.stage.*;
/** Uses logical visual bounds, including taskbar, current monitor and DPI scale. */
public final class WindowPlacement {
 private WindowPlacement(){}
 public static void center(Window window,Window owner){
  var reference=owner==null?window:owner;
  var screens=Screen.getScreensForRectangle(reference.getX()+reference.getWidth()/2,reference.getY()+reference.getHeight()/2,1,1);
  if(screens.isEmpty())screens=Screen.getScreensForRectangle(reference.getX(),reference.getY(),reference.getWidth(),reference.getHeight());
  var bounds=(screens.isEmpty()?Screen.getPrimary():screens.getFirst()).getVisualBounds();
  if(window instanceof Stage stage){stage.setMinWidth(Math.min(stage.getMinWidth(),bounds.getWidth()-24));stage.setMinHeight(Math.min(stage.getMinHeight(),bounds.getHeight()-24));}
  window.setWidth(Math.min(window.getWidth(),bounds.getWidth()-24));window.setHeight(Math.min(window.getHeight(),bounds.getHeight()-24));
  double x=owner==null?bounds.getMinX()+(bounds.getWidth()-window.getWidth())/2:owner.getX()+(owner.getWidth()-window.getWidth())/2;
  double y=owner==null?bounds.getMinY()+(bounds.getHeight()-window.getHeight())/2:owner.getY()+(owner.getHeight()-window.getHeight())/2;
  window.setX(Math.max(bounds.getMinX(),Math.min(x,bounds.getMaxX()-window.getWidth())));window.setY(Math.max(bounds.getMinY(),Math.min(y,bounds.getMaxY()-window.getHeight())));
 }
}
