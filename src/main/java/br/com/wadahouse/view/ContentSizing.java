package br.com.wadahouse.view;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.Region;

/** Content-aware measurements for standard FXML controls; creates no layout or business state. */
public final class ContentSizing {
    private ContentSizing(){ }
    public static void install(Parent root){
        for(Node node:root.lookupAll(".content-table"))if(node instanceof TableView<?> table && !table.getProperties().containsKey(ContentSizing.class)){
            var sizing=new TableSize(table);table.getProperties().put(ContentSizing.class,sizing);sizing.schedule();
        }
        for(Node node:root.lookupAll(".content-tabs"))if(node instanceof TabPane tabs && !tabs.getProperties().containsKey(ContentSizing.class)){
            var sizing=new TabSize(tabs);tabs.getProperties().put(ContentSizing.class,sizing);sizing.schedule();
        }
    }
    private abstract static class Measurement implements Runnable {
        private boolean queued;
        void schedule(){if(queued)return;queued=true;Platform.runLater(()->{queued=false;run();});}
        final ChangeListener<Object> changed=(o,before,after)->schedule();
        void height(Region node,double value){
            if(Math.abs(node.getPrefHeight()-value)<0.5)return;
            node.setMinHeight(value);node.setPrefHeight(value);node.setMaxHeight(value);
        }
    }
    private static final class TableSize extends Measurement {
        final TableView<?> table;
        final ListChangeListener<Object> rows=c->schedule();
        TableSize(TableView<?> table){
            this.table=table;
            table.getItems().addListener(rows);
            table.itemsProperty().addListener((o,a,b)->{if(a!=null)a.removeListener(rows);if(b!=null)b.addListener(rows);schedule();});
            table.widthProperty().addListener(changed);table.fixedCellSizeProperty().addListener(changed);
            table.skinProperty().addListener((o,a,b)->schedule());table.sceneProperty().addListener(changed);
        }
        @Override public void run(){
            if(table.getScene()==null || table.getSkin()==null)return;
            Node header=table.lookup(".column-header-background");
            if(!(header instanceof Region area))return;
            double cell=table.getFixedCellSize();if(cell<=0)return;
            cell=table.snapSizeY(cell); // Native display scaling can round each row up independently.
            double chrome=Math.max(area.getLayoutBounds().getHeight(),area.prefHeight(-1))+table.getInsets().getTop()+table.getInsets().getBottom();
            for(Node n:table.lookupAll(".scroll-bar"))if(n instanceof ScrollBar bar && bar.getOrientation()==Orientation.HORIZONTAL){
                if(bar.getProperties().putIfAbsent(ContentSizing.class,Boolean.TRUE)==null)bar.visibleProperty().addListener(changed);
                if(bar.isVisible())chrome+=Math.max(bar.getHeight(),bar.prefHeight(-1));
            }
            height(table,Math.ceil(chrome+Math.max(1,Math.min(5,table.getItems().size()))*cell+2));
        }
    }
    private static final class TabSize extends Measurement {
        final TabPane tabs;
        Region active;
        TabSize(TabPane tabs){this.tabs=tabs;tabs.widthProperty().addListener(changed);tabs.skinProperty().addListener(changed);tabs.getSelectionModel().selectedItemProperty().addListener((o,a,b)->schedule());}
        @Override public void run(){
            var selected=tabs.getSelectionModel().getSelectedItem();
            if(selected==null || !(selected.getContent() instanceof Region content))return;
            if(active!=content){if(active!=null)active.needsLayoutProperty().removeListener(changed);active=content;active.needsLayoutProperty().addListener(changed);}
            Node header=tabs.lookup(".tab-header-area");if(!(header instanceof Region area))return;
            double width=Math.max(0,tabs.getWidth()-tabs.getInsets().getLeft()-tabs.getInsets().getRight());
            height(tabs,Math.ceil(content.prefHeight(width)+area.prefHeight(width)+tabs.getInsets().getTop()+tabs.getInsets().getBottom()+8));
        }
    }
}
