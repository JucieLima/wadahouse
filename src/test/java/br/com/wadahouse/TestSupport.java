package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import br.com.wadahouse.service.AuthenticationService;
import br.com.wadahouse.service.PasswordService;
import java.nio.file.Path;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Credenciais exclusivamente de testes; não compõem o artefato de produção. */
final class TestSupport {
    static final String PASSWORD = "Senha exclusiva dos testes!";
    static final String HASH = new PasswordService().hash(PASSWORD);

    static ConfigurableApplicationContext start(Path directory) {
        return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE).headless(false)
                .run("--wadahouse.data-dir=" + directory, "--wadahouse.biometric.enabled=false", "--wadahouse.automation.enabled=false", "--wadahouse.bootstrap.username=jucie",
                        "--wadahouse.bootstrap.name=Juciê Lima", "--wadahouse.bootstrap.password-hash=" + HASH);
    }

    static int seedStudents(br.com.wadahouse.service.StudentService service) {
        for(int i=1;i<=5;i++)service.save(new br.com.wadahouse.model.Student(null,"Aluno de teste "+i,"","",null,null,null,true));
        return 5;
    }
    static void loginDeveloper(ConfigurableApplicationContext context) {
        context.getBean(JdbcTemplate.class).update("UPDATE app_user SET must_change_password = 0 WHERE username = 'jucie'");
        context.getBean(AuthenticationService.class).login("jucie", PASSWORD);
    }
}
