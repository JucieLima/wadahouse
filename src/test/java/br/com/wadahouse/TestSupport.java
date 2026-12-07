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
    static final String PASSWORD = "Senha exclusiva dos testes 42!";
    static final String HASH = new PasswordService().hash(PASSWORD);

    static void biometricKey(Path directory) {
        try {
            java.nio.file.Files.createDirectories(directory);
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

    /** Only isolated JUnit fixtures: remove the host sandbox's inherited access from the data root. */
    static void secureTestDirectory(Path directory){
        try{var acl=java.nio.file.Files.getFileAttributeView(directory,java.nio.file.attribute.AclFileAttributeView.class);
            if(acl!=null){var owner=java.nio.file.Files.getOwner(directory);acl.setAcl(java.util.List.of(java.nio.file.attribute.AclEntry.newBuilder().setType(java.nio.file.attribute.AclEntryType.ALLOW).setPrincipal(owner).setPermissions(java.nio.file.attribute.AclEntryPermission.values()).setFlags(java.nio.file.attribute.AclEntryFlag.DIRECTORY_INHERIT,java.nio.file.attribute.AclEntryFlag.FILE_INHERIT).build()));}
            else java.nio.file.Files.setPosixFilePermissions(directory,java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        }catch(java.io.IOException e){throw new IllegalStateException("Não foi possível isolar a fixture temporária.",e);}
    }
    static ConfigurableApplicationContext start(Path directory) {
        // Tests must never read a production key inherited from the developer's environment.
        if(System.getProperty("wadahouse.biometric.key-file")==null)System.setProperty("wadahouse.biometric.key-file","");
        if("boot".equals(System.getProperty("wadahouse.test.fixture")))return startBoot(directory);
        var context=new org.springframework.context.annotation.AnnotationConfigApplicationContext();
        context.getEnvironment().setActiveProfiles("test","service-test-fixture");
        context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("isolated-test",java.util.Map.of(
            "wadahouse.data-dir",directory.toString(),"wadahouse.biometric.default-key-file",directory.resolve("secrets/biometric.key").toString(),
            "wadahouse.biometric.enabled","false","wadahouse.automation.enabled","false",
            "wadahouse.bootstrap.username","jucie","wadahouse.bootstrap.name","Juciê Lima","wadahouse.bootstrap.password-hash",HASH)));
        String selected=System.getProperty("wadahouse.biometric.key-file","");
        String fixtureKey=!selected.isBlank()&&Path.of(selected).toAbsolutePath().normalize().startsWith(directory.toAbsolutePath().normalize())?selected:"";
        context.registerBean("isolatedBiometricKeyFiles",br.com.wadahouse.service.biometric.BiometricKeyFiles.class,
            ()->new br.com.wadahouse.service.biometric.BiometricKeyFiles(directory,directory.resolve("secrets/biometric.key"),()->fixtureKey),definition->definition.setPrimary(true));
        try{
            context.register(ServiceTestConfiguration.class);context.refresh();
            TestRunDiagnostics.serviceOpened.incrementAndGet();
            context.addApplicationListener(event->{if(event instanceof org.springframework.context.event.ContextClosedEvent closed&&closed.getApplicationContext()==context)TestRunDiagnostics.serviceClosed.incrementAndGet();});
            new org.springframework.transaction.support.TransactionTemplate(context.getBean(org.springframework.transaction.PlatformTransactionManager.class))
                .executeWithoutResult(tx->context.getBeansWithAnnotation(org.springframework.stereotype.Repository.class));
            context.getBean(br.com.wadahouse.service.DeveloperProvisioning.class).run(new org.springframework.boot.DefaultApplicationArguments());
            context.getBean(br.com.wadahouse.view.ThemeManager.class);
            return context;
        }catch(RuntimeException|Error failure){context.close();throw failure;}
    }
    static ConfigurableApplicationContext startBoot(Path directory){
        return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE).headless(false)
            .run("--spring.profiles.active=test","--wadahouse.data-dir="+directory,"--wadahouse.biometric.default-key-file="+directory.resolve("secrets/biometric.key"),
                "--wadahouse.biometric.enabled=false","--wadahouse.automation.enabled=false","--wadahouse.bootstrap.username=jucie",
                "--wadahouse.bootstrap.name=Juciê Lima","--wadahouse.bootstrap.password-hash="+HASH);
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
