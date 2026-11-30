package br.com.wadahouse;
import br.com.wadahouse.view.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.model.Role;
import br.com.wadahouse.repository.UserRepository;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
class AppearancePreferencesTest {
    @TempDir Path directory;
    @Test void defaultsToKimuraAndRestoresBothChoicesWithoutTouchingOtherFiles() throws Exception {
        var preferences=new AppearancePreferences(directory);assertThat(preferences.read()).isEqualTo(VisualTheme.KIMURA_WADA);
        Files.writeString(directory.resolve("preserved.txt"),"dados preservados");
        for(var theme:VisualTheme.values()){preferences.save(theme);assertThat(new AppearancePreferences(directory).read()).isEqualTo(theme);}
        assertThat(Files.readString(directory.resolve("preserved.txt"))).isEqualTo("dados preservados");
        assertThatThrownBy(()->preferences.save(null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(preferences.read()).isEqualTo(VisualTheme.ORIGINAL);
        Files.writeString(directory.resolve("appearance.properties"),"identity=INEXISTENTE");
        assertThatThrownBy(preferences::read).isInstanceOf(java.io.IOException.class);
    }
    @Test void onlyAdministratorsPersistAppearanceAndInstitutionalRevisionIsPreserved() throws Exception {
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var manager=context.getBean(ThemeManager.class);var jdbc=context.getBean(JdbcTemplate.class);
            var before=jdbc.queryForMap("SELECT * FROM academy_settings WHERE id=1");
            manager.persist(VisualTheme.ORIGINAL);assertThat(new AppearancePreferences(directory).read()).isEqualTo(VisualTheme.ORIGINAL);
            assertThat(jdbc.queryForMap("SELECT * FROM academy_settings WHERE id=1")).isEqualTo(before);
            long teacher=context.getBean(UserRepository.class).insert("theme-teacher","Professor",TestSupport.HASH,Role.TEACHER,true,null);
            jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",teacher);
            context.getBean(AuthenticationService.class).login("theme-teacher",TestSupport.PASSWORD);
            assertThatThrownBy(()->manager.persist(VisualTheme.KIMURA_WADA)).isInstanceOf(SecurityException.class);
            assertThat(new AppearancePreferences(directory).read()).isEqualTo(VisualTheme.ORIGINAL);
        }
    }
}
