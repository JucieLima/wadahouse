package br.com.wadahouse.view;

import br.com.wadahouse.controller.AccountController;
import br.com.wadahouse.service.AuthenticationService;
import br.com.wadahouse.service.AccountProfileService;
import br.com.wadahouse.model.User;
import java.util.function.Consumer;
import javafx.scene.layout.VBox;

public final class AccountView {
    private AccountView() { }
    public record Page(VBox root,AccountController controller) { }
    public static Page create(AuthenticationService auth,AccountProfileService profiles,Consumer<User> onUpdated) {
        var controller=new AccountController(auth,profiles,onUpdated);
        return new Page(FxmlViews.load("/fxml/account.fxml",controller),controller);
    }
}
