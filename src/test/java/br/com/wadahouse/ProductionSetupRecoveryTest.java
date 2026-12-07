package br.com.wadahouse;

import br.com.wadahouse.config.*;
import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import br.com.wadahouse.view.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class ProductionSetupRecoveryTest {
    @TempDir Path directory;
    static final String PASSWORD="Minha frase segura inicial 42!", NEXT="Outra frase segura e pessoal 73!";
    String previous;
    @BeforeEach void isolate(){TestSupport.secureTestDirectory(directory);previous=System.getProperty("wadahouse.biometric.key-file");System.setProperty("wadahouse.biometric.key-file","");}
    @AfterEach void restore(){if(previous==null)System.clearProperty("wadahouse.biometric.key-file");else System.setProperty("wadahouse.biometric.key-file",previous);}
    static ConfigurableApplicationContext start(Path root){return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE).headless(false)
        .run("--spring.profiles.active=production","--logging.file.name=","--wadahouse.data-dir="+root,"--wadahouse.biometric.enabled=false","--wadahouse.automation.enabled=false",
            "--wadahouse.bootstrap.username=must-not-exist","--wadahouse.bootstrap.password-hash=must-not-be-used");}
    static InitialSetupService.Request request(){return new InitialSetupService.Request("Academia isolada","Fortaleza","CE"," Admin.Local ","Administrador inicial","admin@example.invalid",PASSWORD,PASSWORD,"ORIGINAL");}
    static void setup(ConfigurableApplicationContext c){var security=c.getBean(AccessRecoveryService.class);c.getBean(InitialSetupService.class).finish(request(),security.prepareCode(),true);}
    @Test void cleanProductionCreatesOnlyAdminAndKeepsIdentityAcrossRestartAndDatabaseLoss() throws Exception {
        byte[] key;
        try(var c=start(directory)){
            var setup=c.getBean(InitialSetupService.class);var users=c.getBean(UserRepository.class);var recovery=c.getBean(AccessRecoveryService.class);
            assertThat(setup.state()).isEqualTo(InitialSetupService.State.NEW);assertThat(users.list()).isEmpty();
            assertThat(c.getBeansOfType(DeveloperProvisioning.class)).isEmpty();
            var code=recovery.prepareCode();setup.finish(request(),code,true);
            assertThat(users.list()).singleElement().satisfies(u->{assertThat(u.role()).isEqualTo(Role.ADMIN);assertThat(u.passwordChangeRequired()).isFalse();});
            assertThat(c.getBean(JdbcTemplate.class).queryForObject("SELECT hash FROM access_recovery",String.class)).startsWith("$2").doesNotContain(code.text());
            assertThat(c.getBean(AuthenticationService.class).login("admin.local",PASSWORD).role()).isEqualTo(Role.ADMIN);
            assertThat(new AppearancePreferences(directory.resolve("config")).read()).isEqualTo(VisualTheme.ORIGINAL);
            key=Files.readAllBytes(directory.resolve("security/biometric.key"));
            assertThatThrownBy(()->setup.finish(request(),code,true)).isInstanceOf(SecurityException.class);
        }
        try(var c=start(directory)){assertThat(c.getBean(InitialSetupService.class).state()).isEqualTo(InitialSetupService.State.READY);assertThat(Files.readAllBytes(directory.resolve("security/biometric.key"))).isEqualTo(key);}
        Path db=directory.resolve("database/wadahouse.db");Files.move(db,directory.resolve("preserved.db"));
        assertThatThrownBy(()->start(directory)).hasStackTraceContaining("Preserve os arquivos");assertThat(db).doesNotExist();
    }
    @Test void interruptedSetupReusesKeyAndRollsBackAllDatabaseWrites() throws Exception {
        byte[] key;
        try(var c=start(directory)){
            var jdbc=c.getBean(JdbcTemplate.class);var security=c.getBean(AccessRecoveryService.class);var setup=c.getBean(InitialSetupService.class);
            jdbc.execute("CREATE TRIGGER injected_setup_failure BEFORE INSERT ON security_event WHEN NEW.event_type='SETUP_COMPLETED' BEGIN SELECT RAISE(ABORT,'injected failure'); END");
            assertThatThrownBy(()->setup.finish(request(),security.prepareCode(),true)).isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user",Integer.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT revision FROM academy_settings",Integer.class)).isZero();
            assertThat(setup.state()).isEqualTo(InitialSetupService.State.NEW);key=Files.readAllBytes(directory.resolve("security/biometric.key"));
            jdbc.execute("DROP TRIGGER injected_setup_failure");
        }
        try(var c=start(directory)){setup(c);assertThat(Files.readAllBytes(directory.resolve("security/biometric.key"))).isEqualTo(key);}
    }
    @Test void corruptOrDivergentDatabaseNeverOpensWizard() throws Exception {
        Files.createDirectories(directory.resolve("database"));Path db=directory.resolve("database/wadahouse.db");Files.writeString(db,"not a SQLite database");
        assertThatThrownBy(()->start(directory)).isInstanceOf(RuntimeException.class);assertThat(Files.readString(db)).isEqualTo("not a SQLite database");
    }
    @Test void interruptionBeforeSqliteAllocationCanResumeWithoutCreatingCredentials() throws Exception {
        var env=new org.springframework.mock.env.MockEnvironment().withProperty("wadahouse.data-dir",directory.toString());env.setActiveProfiles("production");
        try(var paths=new StoragePaths(env)){assertThat(Files.size(paths.database())).isZero();}
        try(var c=start(directory)){
            assertThat(c.getBean(InitialSetupService.class).state()).isEqualTo(InitialSetupService.State.NEW);
            assertThat(c.getBean(UserRepository.class).list()).isEmpty();
            assertThat(directory.resolve("security/biometric.key")).doesNotExist();setup(c);
        }
    }
    @Test void committedSetupRepairsExternalIntentButRejectsAnotherInstallationIdentity() throws Exception {
        try(var c=start(directory)){
            setup(c);
            assertThatThrownBy(()->start(directory)).isInstanceOf(RuntimeException.class);
            c.getBean(JdbcTemplate.class).update("INSERT INTO app_setting(key,value) VALUES('setup.theme','ORIGINAL')");
        }
        Path marker=directory.resolve("config/installation.properties");var properties=new Properties();
        try(var in=Files.newInputStream(marker)){properties.load(in);}properties.setProperty("state","PENDING");
        try(var out=Files.newOutputStream(marker)){properties.store(out,"interrupted final confirmation fixture");}
        Files.delete(directory.resolve("config/appearance.properties"));
        try(var c=start(directory)){
            var setup=c.getBean(InitialSetupService.class);assertThat(setup.state()).isEqualTo(InitialSetupService.State.READY);setup.syncTheme();
            assertThat(new AppearancePreferences(directory.resolve("config")).read()).isEqualTo(VisualTheme.ORIGINAL);
            assertThat(c.getBean(UserRepository.class).list()).hasSize(1);
            var jdbc=c.getBean(JdbcTemplate.class);jdbc.update("DELETE FROM app_setting WHERE key='setup.complete'");
            var paths=c.getBean(StoragePaths.class);paths.mark(paths.installationId(),"COMMITTING");
            assertThatThrownBy(setup::state).isInstanceOf(IllegalStateException.class).hasMessageContaining("incompleta");
            jdbc.update("INSERT INTO app_setting(key,value) VALUES('setup.complete','true')");
        }
        properties.setProperty("id",UUID.randomUUID().toString());properties.setProperty("state","COMPLETE");
        try(var out=Files.newOutputStream(marker)){properties.store(out,"different installation fixture");}
        try(var c=start(directory)){
            assertThatThrownBy(()->c.getBean(InitialSetupService.class).state()).isInstanceOf(IllegalStateException.class).hasMessageContaining("marcador");
            assertThat(c.getBean(UserRepository.class).list()).hasSize(1);
        }
    }
    @Test void legacyUsersHashesPhotosAndMissingKeyArePreserved() throws Exception {
        Path legacy=directory.resolve("dev");String hash;
        try(var c=TestSupport.start(legacy)){
            var jdbc=c.getBean(JdbcTemplate.class);hash=jdbc.queryForObject("SELECT password_hash FROM app_user",String.class);
            jdbc.update("INSERT INTO account_photo(user_id,image,revision) SELECT id,x'010203',1 FROM app_user");
        }
        Path prod=directory.resolve("prod");Files.createDirectories(prod.resolve("database"));Files.copy(legacy.resolve("wadahouse.db"),prod.resolve("database/wadahouse.db"));
        try(var c=start(prod)){
            assertThat(c.getBean(InitialSetupService.class).state()).isEqualTo(InitialSetupService.State.READY);
            var jdbc=c.getBean(JdbcTemplate.class);assertThat(jdbc.queryForObject("SELECT password_hash FROM app_user",String.class)).isEqualTo(hash);
            assertThat(jdbc.queryForObject("SELECT image FROM account_photo",byte[].class)).containsExactly(1,2,3);
            assertThat(prod.resolve("security/biometric.key")).doesNotExist();
        }
    }
    @Test void recoveryIsSingleUseTransactionalAndNeverChangesBiometricKeyOrRole() throws Exception {
        try(var c=start(directory)){
            setup(c);var auth=c.getBean(AuthenticationService.class);auth.login("admin.local",PASSWORD);
            var security=c.getBean(AccessRecoveryService.class);long stamp=c.getBean(SessionService.class).generation();
            var old=security.prepareCode();String input=old.text().toLowerCase(Locale.ROOT).replace('-',' ');security.replace(stamp,PASSWORD,old,true);
            byte[] key=Files.readAllBytes(directory.resolve("security/biometric.key"));
            var student=c.getBean(StudentService.class).save(new Student(null,"Aluno fictício de teste","","",null,null,null,true));
            var templates=c.getBean(BiometricTemplateRepository.class);
            templates.store(new StudentBiometric("fixture",student.id(),"test-device",991,"Teste",java.time.Instant.now()),"SYNTHETIC-TEST-ONLY","test");
            byte[] encrypted=c.getBean(JdbcTemplate.class).queryForObject("SELECT encrypted FROM biometric_template",byte[].class);
            var permit=security.validate("admin.local",input);var competing=security.validate("admin.local",input);var next=security.prepareCode();
            var jdbc=c.getBean(JdbcTemplate.class);jdbc.execute("CREATE TRIGGER injected_recovery_failure BEFORE INSERT ON security_event WHEN NEW.event_type='PASSWORD_RECOVERED' BEGIN SELECT RAISE(ABORT,'injected failure'); END");
            assertThatThrownBy(()->security.recover(permit,NEXT,NEXT,next,true)).isInstanceOf(RuntimeException.class);
            assertThat(auth.login("admin.local",PASSWORD).role()).isEqualTo(Role.ADMIN);jdbc.execute("DROP TRIGGER injected_recovery_failure");
            security.recover(permit,NEXT,NEXT,next,true);
            assertThatThrownBy(()->security.recover(competing,NEXT,NEXT,security.prepareCode(),true)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(()->security.validate("admin.local",input)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(()->auth.login("admin.local",PASSWORD)).isInstanceOf(IllegalArgumentException.class);
            assertThat(auth.login("admin.local",NEXT).role()).isEqualTo(Role.ADMIN);
            assertThat(security.validate("admin.local",next.text())).isNotNull();assertThat(Files.readAllBytes(directory.resolve("security/biometric.key"))).isEqualTo(key);
            assertThat(jdbc.queryForObject("SELECT encrypted FROM biometric_template",byte[].class)).isEqualTo(encrypted);
            assertThat(templates.read("test-device",991)).contains("SYNTHETIC-TEST-ONLY");
            assertThat(jdbc.queryForObject("SELECT group_concat(event_type || outcome) FROM security_event",String.class)).doesNotContain(old.text(),next.text(),PASSWORD,NEXT);
        }
    }
    @Test void throttlingPersistsAndDisabledOrOtherAccountsCannotRecover() {
        String code;
        try(var c=start(directory)){
            setup(c);var security=c.getBean(AccessRecoveryService.class);var auth=c.getBean(AuthenticationService.class);auth.login("admin.local",PASSWORD);
            var issued=security.prepareCode();code=issued.text();security.replace(c.getBean(SessionService.class).generation(),PASSWORD,issued,true);
            for(int i=0;i<6;i++)assertThatThrownBy(()->security.validate("unknown",issued.text())).isInstanceOf(IllegalArgumentException.class);
            assertThat(c.getBean(JdbcTemplate.class).queryForObject("SELECT retry_after FROM access_throttle",Long.class)).isGreaterThan(0);
            c.getBean(JdbcTemplate.class).update("UPDATE access_throttle SET retry_after=?",System.currentTimeMillis()+60_000);
        }
        try(var c=start(directory)){
            var security=c.getBean(AccessRecoveryService.class);assertThatThrownBy(()->security.validate("admin.local",code)).isInstanceOf(IllegalArgumentException.class);
            var jdbc=c.getBean(JdbcTemplate.class);jdbc.update("UPDATE access_throttle SET retry_after=0");jdbc.update("UPDATE app_user SET active=0");
            assertThatThrownBy(()->security.validate("admin.local",code)).isInstanceOf(IllegalArgumentException.class);
            assertThat(c.getBean(InitialSetupService.class).state()).isEqualTo(InitialSetupService.State.RECOVERY_REQUIRED);
        }
    }
    @Test void ownCodeRequiresPasswordAndAdminResetRespectsHierarchyAndLastAdministrator() {
        try(var c=start(directory)){
            setup(c);var auth=c.getBean(AuthenticationService.class);auth.login("admin.local",PASSWORD);var security=c.getBean(AccessRecoveryService.class);long stamp=c.getBean(SessionService.class).generation();
            assertThatThrownBy(()->security.prepareForAccount(stamp,"wrong")).isInstanceOf(IllegalArgumentException.class);
            var users=c.getBean(UserRepository.class);var service=c.getBean(UserManagementService.class);var admin=users.find("admin.local").orElseThrow();
            assertThatThrownBy(()->service.save(admin.id(),admin.username(),admin.name(),Role.TEACHER,true,null,null)).isInstanceOf(IllegalArgumentException.class);
            long developer=users.insert("legacy-dev","Legado",TestSupport.HASH,Role.DEVELOPER,true,null);
            assertThatThrownBy(()->security.resetByAdministrator(stamp,developer,PASSWORD,NEXT,NEXT)).isInstanceOf(SecurityException.class);
            var teacher=service.save(null,"teacher","Professor",Role.TEACHER,true,null,PASSWORD);
            c.getBean(JdbcTemplate.class).update("UPDATE app_user SET failed_attempts=4,locked_until=? WHERE id=?",System.currentTimeMillis()+60_000,teacher.id());
            security.resetByAdministrator(stamp,teacher.id(),PASSWORD,NEXT,NEXT);
            auth.logout();assertThat(auth.login("teacher",NEXT).passwordChangeRequired()).isTrue();
            assertThatThrownBy(()->security.prepareForAccount(c.getBean(SessionService.class).generation(),NEXT)).isInstanceOf(SecurityException.class);
            auth.changePassword(NEXT,"Minha senha pessoal nova 82!","Minha senha pessoal nova 82!");
            assertThatThrownBy(()->security.resetByAdministrator(c.getBean(SessionService.class).generation(),admin.id(),"Minha senha pessoal nova 82!",NEXT,NEXT)).isInstanceOf(SecurityException.class);
        }
    }
    @Test void simultaneousUseHasExactlyOneWinner() throws Exception {
        try(var c=start(directory)){
            setup(c);var auth=c.getBean(AuthenticationService.class);auth.login("admin.local",PASSWORD);var security=c.getBean(AccessRecoveryService.class);
            var code=security.prepareForAccount(c.getBean(SessionService.class).generation(),PASSWORD);security.replace(c.getBean(SessionService.class).generation(),PASSWORD,code,true);
            var a=security.validate("admin.local",code.text());var b=security.validate("admin.local",code.text());var next=security.prepareCode();
            var gate=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
            try{
                var tasks=List.of(a,b).stream().map(permit->pool.submit(()->{gate.await();try{security.recover(permit,NEXT,NEXT,next,true);return true;}catch(RuntimeException e){return false;}})).toList();gate.countDown();
                int winners=0;for(var result:tasks)if(result.get(15,TimeUnit.SECONDS))winners++;assertThat(winners).isEqualTo(1);
            }finally{pool.shutdownNow();}
        }
    }
}
