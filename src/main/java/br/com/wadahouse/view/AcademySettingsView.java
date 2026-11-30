package br.com.wadahouse.view;

import br.com.wadahouse.controller.AcademySettingsController;
import br.com.wadahouse.service.AcademySettingsService;
import br.com.wadahouse.service.AuthorizationService;
import br.com.wadahouse.service.BiometricDeviceManager;
import javafx.scene.layout.VBox;

public final class AcademySettingsView {
    private AcademySettingsView() { }
    public record Page(VBox root,AcademySettingsController controller) { }
    public static Page create(AcademySettingsService service,BiometricDeviceManager devices,AuthorizationService authorization,br.com.wadahouse.service.BiometricKeyService keys){
        var controller=new AcademySettingsController(service,devices,authorization,keys);
        return new Page(FxmlViews.load("/fxml/academy-settings.fxml",controller),controller);
    }
}
