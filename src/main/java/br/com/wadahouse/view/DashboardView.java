package br.com.wadahouse.view;

import br.com.wadahouse.controller.DashboardController;
import br.com.wadahouse.service.DashboardService;
import java.util.function.Consumer;
import javafx.scene.layout.VBox;

public final class DashboardView {
    private DashboardView() { }
    public record Page(VBox root,DashboardController controller) { }
    public static Page create(DashboardService service,Consumer<NavigationPage> navigate,Runnable settings){
        var controller=new DashboardController(service,navigate,settings);
        return new Page(FxmlViews.load("/fxml/dashboard.fxml",controller),controller);
    }
}
