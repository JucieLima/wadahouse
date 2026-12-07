package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.UserRepository;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class AccountProfileServiceTest {
    @TempDir Path directory;
    private AccountData complete(){return new AccountData("Nome atualizado","perfil@example.com","(84) 99999-1234","1982-01-15","59000-000","Rua do Perfil","12","Casa","Centro","Natal","RN","81,25","Contato","(84) 3333-1234");}
    private AccountData nameOnly(String name){return new AccountData(name,"","","","","","","","","","","","","");}

    @Test void photoPersistsIndependentlyAndRejectsConflictsInvalidFilesAndChangedSessions() throws Exception {
        Path file=directory.resolve("photo.png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(120,80,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",file.toFile());
        byte[] saved;
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AccountProfileService.class);var before=service.load();
            assertThat(before.photo().bytes()).isNull();
            var photo=service.savePhoto(before.generation(),0,file);saved=photo.bytes();
            assertThat(photo.revision()).isEqualTo(1);
            assertThat(service.loadPhoto(before.generation()).bytes()).isEqualTo(saved);
            var decoded=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(saved));
            assertThat(decoded.getWidth()).isEqualTo(512);assertThat(decoded.getHeight()).isEqualTo(512);
            assertThat(service.load().data()).isEqualTo(before.data());assertThat(service.load().revision()).isEqualTo(before.revision());
            assertThatThrownBy(()->service.savePhoto(before.generation(),0,file)).hasMessageContaining("outra tela");
            assertThat(service.savePhoto(before.generation(),1,file).revision()).isEqualTo(2);
            Path invalid=directory.resolve("invalid.png");java.nio.file.Files.writeString(invalid,"not an image");
            assertThatThrownBy(()->service.savePhoto(before.generation(),2,invalid)).hasMessageContaining("PNG ou JPEG");
            Path large=directory.resolve("large.png");java.nio.file.Files.write(large,new byte[5*1024*1024+1]);
            assertThatThrownBy(()->service.savePhoto(before.generation(),2,large)).hasMessageContaining("5 MB");
            var jdbc=context.getBean(JdbcTemplate.class);
            jdbc.update("UPDATE app_user SET must_change_password=1 WHERE username='jucie'");
            assertThatThrownBy(()->service.savePhoto(before.generation(),2,file)).hasMessageContaining("senha pessoal");
            jdbc.update("UPDATE app_user SET must_change_password=0 WHERE username='jucie'");
            context.getBean(AuthenticationService.class).logout();TestSupport.loginDeveloper(context);
            assertThatThrownBy(()->service.savePhoto(before.generation(),2,file)).isInstanceOf(SecurityException.class);
            assertThatThrownBy(()->service.loadPhoto(before.generation())).isInstanceOf(SecurityException.class);
        }
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var photo=context.getBean(AccountProfileService.class).load().photo();
            assertThat(photo.bytes()).isEqualTo(saved);assertThat(photo.revision()).isEqualTo(2);
        }
    }

    @Test void savesOwnFieldsAtomicallyPreservesRestrictedAndSurvivesRestart(){
        long id;
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AccountProfileService.class);
            var auth=context.getBean(AuthenticationService.class);var jdbc=context.getBean(JdbcTemplate.class);
            id=auth.requireUser().id();
            jdbc.update("UPDATE app_user SET belt='Faixa histórica',degrees=3 WHERE id=?",id);
            String hash=context.getBean(UserRepository.class).passwordHash(id);
            var before=service.load();assertThat(before.graduation()).isEqualTo("Sem vínculo acadêmico");
            var saved=service.save(before.generation(),before.revision(),complete());
            assertThat(saved.data().name()).isEqualTo("Nome atualizado");assertThat(saved.data().weight()).isEqualTo("81.25");
            assertThat(saved.revision()).isGreaterThan(before.revision());assertThat(saved.updatedAt()).isNotBlank();
            assertThat(auth.requireUser().name()).isEqualTo("Nome atualizado");
            assertThat(saved.user().role()).isEqualTo(Role.DEVELOPER);assertThat(saved.user().username()).isEqualTo("jucie");
            assertThat(saved.user().profile().belt()).isEqualTo("Faixa histórica");assertThat(saved.user().profile().degrees()).isEqualTo(3);
            assertThat(saved.user().studentId()).isNull();assertThat(saved.user().passwordChangeRequired()).isFalse();
            assertThat(context.getBean(UserRepository.class).passwordHash(id)).isEqualTo(hash);
            assertThat(saved.user().profile().address()).contains("Rua do Perfil","Natal","RN");
        }
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var saved=context.getBean(AccountProfileService.class).load();
            assertThat(saved.user().id()).isEqualTo(id);assertThat(saved.data().street()).isEqualTo("Rua do Perfil");
            assertThat(saved.data().emergencyPhone()).isEqualTo("(84) 3333-1234");
        }
    }
    @Test void keepsLegacyFreeTextUntilExplicitReplacementAndMigrationIsIdempotent(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var jdbc=context.getBean(JdbcTemplate.class);
            jdbc.update("UPDATE app_user SET address=?,emergency_contact=?,phone=?","Endereço antigo / sem separação confiável","Parente sem padrão de telefone","+351 912 345 678");
            var service=context.getBean(AccountProfileService.class);var old=service.load();
            assertThat(old.data().street()).isEmpty();assertThat(old.data().emergencyName()).isEmpty();
            var d=old.data();var changed=new AccountData("Nome alterado",d.email(),d.phone(),d.birthDate(),d.postalCode(),d.street(),d.number(),d.complement(),d.neighborhood(),d.city(),d.state(),d.weight(),d.emergencyName(),d.emergencyPhone());
            var result=service.save(old.generation(),old.revision(),changed);
            assertThat(result.user().profile().address()).isEqualTo("Endereço antigo / sem separação confiável");
            assertThat(result.user().profile().emergencyContact()).isEqualTo("Parente sem padrão de telefone");
            assertThat(result.data().phone()).isEqualTo("+351 912 345 678");
        }
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var loaded=context.getBean(AccountProfileService.class).load();
            assertThat(loaded.user().profile().address()).isEqualTo("Endereço antigo / sem separação confiável");
            assertThat(loaded.data().street()).isEmpty();
        }
    }
    @Test void rejectsAllInvalidFieldsWithoutPartialWrites(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AccountProfileService.class);var old=service.load();
            var invalid=new AccountData("","invalido","(84) 99___-____",LocalDate.now().plusDays(1).toString(),"590__-___","","n".repeat(21),"c".repeat(151),"b".repeat(101),"","XX","501","e".repeat(151),"123");
            assertThat(AccountProfileService.validate(invalid).keySet()).contains("name","email","phone","birthDate","postalCode","street","city","state","weight","emergencyName","emergencyPhone","number","complement","neighborhood");
            assertThatThrownBy(()->service.save(old.generation(),old.revision(),invalid)).isInstanceOf(IllegalArgumentException.class);
            assertThat(service.load().data()).isEqualTo(old.data());assertThat(service.load().revision()).isEqualTo(old.revision());
            assertThat(AccountProfileService.validate(nameOnly("Nome válido"))).isEmpty();
        }
    }
    @Test void rollsBackMainProfileAndRevisionWhenDetailsCannotBeWritten(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AccountProfileService.class);var old=service.load();
            context.getBean(JdbcTemplate.class).execute("CREATE TRIGGER test_details_failure BEFORE INSERT ON account_details BEGIN SELECT RAISE(ABORT,'test failure'); END");
            assertThatThrownBy(()->service.save(old.generation(),old.revision(),complete())).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.load().data()).isEqualTo(old.data());assertThat(service.load().revision()).isEqualTo(old.revision());
        }
    }
    @Test void rejectsStaleRevisionLogoutChangedSessionAndDisabledAccount(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AccountProfileService.class);var old=service.load();
            var auth=context.getBean(AuthenticationService.class);var jdbc=context.getBean(JdbcTemplate.class);
            jdbc.update("UPDATE app_user SET name='Alterado pelo administrador' WHERE username='jucie'");
            assertThatThrownBy(()->service.save(old.generation(),old.revision(),complete())).hasMessageContaining("outra tela");
            assertThat(auth.requireUser().name()).isEqualTo("Alterado pelo administrador");
            auth.logout();assertThatThrownBy(()->service.save(old.generation(),old.revision(),complete())).isInstanceOf(IllegalStateException.class);
            TestSupport.loginDeveloper(context);assertThatThrownBy(()->service.save(old.generation(),old.revision(),complete())).isInstanceOf(SecurityException.class);
            var current=service.load();jdbc.update("UPDATE app_user SET active=0 WHERE username='jucie'");
            assertThatThrownBy(()->service.save(current.generation(),current.revision(),complete())).isInstanceOf(IllegalStateException.class);
        }
    }
    @Test void studentCanEditOnlyOwnProfileAndDoesNotModifyLinkedAcademicData(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var previousSession=context.getBean(AccountProfileService.class).load();
            var jdbc=context.getBean(JdbcTemplate.class);var users=context.getBean(UserRepository.class);
            jdbc.update("INSERT INTO student(full_name,phone,email,belt,active,search_text) VALUES ('Aluno acadêmico','33333333','a@example.com','BLUE',1,'aluno')");
            long student=jdbc.queryForObject("SELECT id FROM student",Long.class);
            long id=users.insert("aluno","Conta pessoal",TestSupport.HASH,Role.STUDENT,true,student);
            jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",id);
            context.getBean(AuthenticationService.class).login("aluno",TestSupport.PASSWORD);
            var service=context.getBean(AccountProfileService.class);var old=service.load();
            assertThatThrownBy(()->service.save(previousSession.generation(),previousSession.revision(),complete())).isInstanceOf(SecurityException.class);
            assertThat(old.graduation()).isEqualTo(Belt.BLUE.toString());
            assertThat(service.save(old.generation(),old.revision(),complete()).data().name()).isEqualTo("Aluno acadêmico");
            assertThat(users.find("jucie").orElseThrow().name()).isEqualTo("Juciê Lima");
            assertThat(users.findById(id).orElseThrow().role()).isEqualTo(Role.STUDENT);
            assertThat(jdbc.queryForObject("SELECT full_name FROM student WHERE id=?",String.class,student)).isEqualTo("Aluno acadêmico");
        }
    }
    @Test void migratesPopulatedLegacyDatabaseWithoutRewritingItsValues() throws Exception {
        try(var connection=java.sql.DriverManager.getConnection("jdbc:sqlite:"+directory.resolve("wadahouse.db"));var sql=connection.createStatement()){
            sql.execute("""
                CREATE TABLE app_user(id INTEGER PRIMARY KEY,username TEXT NOT NULL UNIQUE,name TEXT NOT NULL,
                password_hash TEXT NOT NULL,must_change_password INTEGER NOT NULL DEFAULT 1,email TEXT NOT NULL,
                phone TEXT NOT NULL,address TEXT NOT NULL,birth_date TEXT NOT NULL,belt TEXT NOT NULL,degrees INTEGER NOT NULL,
                weight_kg REAL NOT NULL,emergency_contact TEXT NOT NULL,failed_attempts INTEGER NOT NULL DEFAULT 0,locked_until INTEGER NOT NULL DEFAULT 0)
                """);
            try(var insert=connection.prepareStatement("INSERT INTO app_user VALUES(7,'legado','Nome legado',?,0,'legado@example.com','+351 912 345 678','Endereço livre antigo','1980-01-15','Preta',2,83.5,'Contato livre antigo',0,0)")){
                insert.setString(1,TestSupport.HASH);insert.executeUpdate();
            }
        }
        try(var context=TestSupport.start(directory)){
            context.getBean(AuthenticationService.class).login("legado",TestSupport.PASSWORD);
            var loaded=context.getBean(AccountProfileService.class).load();var profile=loaded.user().profile();
            assertThat(profile.name()).isEqualTo("Nome legado");assertThat(profile.address()).isEqualTo("Endereço livre antigo");
            assertThat(profile.emergencyContact()).isEqualTo("Contato livre antigo");assertThat(profile.phone()).isEqualTo("+351 912 345 678");
            assertThat(profile.weightKg()).isEqualTo(83.5);assertThat(profile.belt()).isEqualTo("Preta");assertThat(profile.degrees()).isEqualTo(2);
            assertThat(loaded.user().role()).isEqualTo(Role.STUDENT);assertThat(loaded.revision()).isZero();assertThat(loaded.updatedAt()).isNull();
            assertThat(loaded.data().street()).isEmpty();assertThat(loaded.graduation()).isEqualTo("Sem vínculo acadêmico");
            assertThat(context.getBean(UserRepository.class).passwordHash(7)).isEqualTo(TestSupport.HASH);
        }
    }
    @Test void requiresInitialPasswordAndKeepsPasswordOperationIndependent(){
        try(var context=TestSupport.start(directory)){
            var auth=context.getBean(AuthenticationService.class);auth.login("jucie",TestSupport.PASSWORD);
            var service=context.getBean(AccountProfileService.class);var first=service.load();
            assertThatThrownBy(()->service.save(first.generation(),first.revision(),complete())).hasMessageContaining("senha pessoal");
            auth.changePassword(first.generation(),TestSupport.PASSWORD,"Nova frase de teste 42!","Nova frase de teste 42!");
            assertThat(service.load().revision()).isEqualTo(first.revision());
            assertThatThrownBy(()->auth.changePassword(first.generation(),"errada","Outra frase válida 77!","Outra frase válida 77!")).hasMessageContaining("não confere");
            assertThatThrownBy(()->auth.changePassword(first.generation(),"Nova frase de teste 42!","Outra frase válida 77!","diferente")).hasMessageContaining("confirmação");
            service.save(first.generation(),first.revision(),complete());
            auth.logout();auth.login("jucie","Nova frase de teste 42!");
            assertThatThrownBy(()->auth.changePassword(first.generation(),"Nova frase de teste 42!","Outra frase válida 77!","Outra frase válida 77!")).isInstanceOf(SecurityException.class);
        }
    }
}
