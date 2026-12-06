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

    static void biometricKey(Path directory) {
        try {
            Path file=directory.resolve("test-only-biometric.key");
            if(!java.nio.file.Files.exists(file)) {
                byte[] secret=new byte[32];new java.security.SecureRandom().nextBytes(secret);
                java.nio.file.Files.writeString(file,java.util.Base64.getEncoder().encodeToString(secret));
                java.util.Arrays.fill(secret,(byte)0);
                var acl=java.nio.file.Files.getFileAttributeView(file,java.nio.file.attribute.AclFileAttributeView.class);
                if(acl!=null)acl.setAcl(java.util.List.of(java.nio.file.attribute.AclEntry.newBuilder().setType(java.nio.file.attribute.AclEntryType.ALLOW).setPrincipal(java.nio.file.Files.getOwner(file)).setPermissions(java.nio.file.attribute.AclEntryPermission.values()).build()));
                else java.nio.file.Files.setPosixFilePermissions(file,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            }
            System.setProperty("wadahouse.biometric.key-file",file.toString());
        }catch(java.io.IOException e) { throw new IllegalStateException(e); }
    }

    static ConfigurableApplicationContext start(Path directory) {
        // Tests must never read a production key inherited from the developer's environment.
        if(System.getProperty("wadahouse.biometric.key-file")==null)System.setProperty("wadahouse.biometric.key-file","");
        return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE).headless(false)
                .run("--spring.profiles.active=test", "--wadahouse.data-dir=" + directory, "--wadahouse.biometric.default-key-file="+directory.resolve("secrets/biometric.key"), "--wadahouse.biometric.enabled=false", "--wadahouse.automation.enabled=false", "--wadahouse.bootstrap.username=jucie",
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
