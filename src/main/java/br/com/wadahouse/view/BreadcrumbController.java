package br.com.wadahouse.view;

import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;

/** Functional hierarchy supplied by the current destination, never navigation history. */
@org.springframework.stereotype.Component
@org.springframework.context.annotation.Scope("prototype")
public final class BreadcrumbController {
    public record Item(String title, Runnable destination) { }
    @FXML private FlowPane root;

    public void show(List<Item> items) {
        root.getChildren().clear();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) root.getChildren().add(new Label("›"));
            Item item = items.get(i);
            boolean current = i == items.size() - 1;
            boolean linked = !current && item.destination() != null;
            var loader = new javafx.fxml.FXMLLoader(getClass().getResource(linked
                    ? "/fxml/components/breadcrumb-item.fxml" : "/fxml/components/breadcrumb-label.fxml"));
            try {
                javafx.scene.control.Labeled node = loader.load();
                node.setText(item.title());
                node.getStyleClass().add(current ? "breadcrumb-current" : "breadcrumb-parent");
                if (node instanceof Button button) button.setOnAction(event -> item.destination().run());
                root.getChildren().add(node);
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("Não foi possível montar a navegação da página.", failure);
            }
        }
        root.setAccessibleText(String.join(" → ", items.stream().map(Item::title).toList()));
    }
}
