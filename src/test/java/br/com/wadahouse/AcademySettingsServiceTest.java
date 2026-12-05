package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class AcademySettingsServiceTest {
    @TempDir Path directory;
    @Test void enrollmentStrategyUsesInstitutionalRevisionAndAtomicRollback(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);var stamp=service.sessionStamp();
            var first=service.load(stamp);assertThat(first.enrollmentStrategy()).isEqualTo(EnrollmentStrategy.MANAGED);
            var saved=service.save(stamp,first.revision(),data(Map.of()),null,50,SoundPreferences.DEFAULT,EnrollmentStrategy.CONVENTIONAL);
            assertThat(saved.enrollmentStrategy()).isEqualTo(EnrollmentStrategy.CONVENTIONAL);
            assertThatThrownBy(()->service.save(stamp,first.revision(),data(Map.of()),null,50,SoundPreferences.DEFAULT,EnrollmentStrategy.MANAGED)).hasMessageContaining("outra tela");
            var jdbc=context.getBean(JdbcTemplate.class);jdbc.execute("CREATE TRIGGER reject_strategy BEFORE UPDATE ON biometric_enrollment_settings BEGIN SELECT RAISE(ABORT,'test'); END");
            assertThatThrownBy(()->service.save(stamp,saved.revision(),data(Map.of()),null,50,new SoundPreferences(false,10),EnrollmentStrategy.MANAGED)).isInstanceOf(DataAccessException.class);
            assertThat(service.load(stamp).revision()).isEqualTo(saved.revision());assertThat(service.load(stamp).sound()).isEqualTo(saved.sound());
        }
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);assertThat(service.load(service.sessionStamp()).enrollmentStrategy()).isEqualTo(EnrollmentStrategy.CONVENTIONAL);
            context.getBean(AuthenticationService.class).logout();assertThatThrownBy(()->service.save(service.sessionStamp(),1,data(Map.of()),null,50,SoundPreferences.DEFAULT,EnrollmentStrategy.MANAGED)).isInstanceOf(RuntimeException.class);
        }
    }
    static AcademyData data(Map<String,String> values){
        return new AcademyData(values.getOrDefault("name","Academia de teste"),values.getOrDefault("tradeName",""),values.getOrDefault("legalName",""),
            values.getOrDefault("cnpj",""),values.getOrDefault("foundedOn",""),values.getOrDefault("responsible",""),values.getOrDefault("postalCode",""),
            values.getOrDefault("street",""),values.getOrDefault("number",""),values.getOrDefault("complement",""),values.getOrDefault("neighborhood",""),
            values.getOrDefault("city",""),values.getOrDefault("state",""),values.getOrDefault("phone",""),values.getOrDefault("whatsapp",""),
            values.getOrDefault("email",""),values.getOrDefault("website",""),values.getOrDefault("instagram",""),values.getOrDefault("opensAt",""),
            values.getOrDefault("closesAt",""),values.getOrDefault("attendanceTarget",""),Set.of(DayOfWeek.MONDAY,DayOfWeek.SATURDAY));
    }
    @Test void applicationLogoIsPublicAndEventsFollowOnlyCommittedSaves() throws Exception {
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);var jdbc=context.getBean(JdbcTemplate.class);
            var events=new java.util.concurrent.CopyOnWriteArrayList<AcademyLogo>();
            context.addApplicationListener(event->{if(event instanceof org.springframework.context.PayloadApplicationEvent<?> payload && payload.getPayload() instanceof AcademyLogo logo)events.add(logo);});
            var prepared=service.prepareLogo(service.sessionStamp(),logo());assertThat(events).isEmpty();
            var saved=service.save(service.sessionStamp(),0,data(Map.of()),prepared);
            assertThat(events).singleElement().satisfies(event->{assertThat(event.image()).isEqualTo(saved.logo());assertThat(event.revision()).isEqualTo(saved.revision());});
            jdbc.execute("CREATE TRIGGER reject_brand_sound BEFORE UPDATE ON sound_settings BEGIN SELECT RAISE(ABORT,'branding rollback test'); END");
            assertThatThrownBy(()->service.save(service.sessionStamp(),saved.revision(),data(Map.of()),null,50,new SoundPreferences(false,20))).isInstanceOf(DataAccessException.class);
            assertThat(events).hasSize(1);assertThat(service.applicationLogo().image()).isEqualTo(saved.logo());
            jdbc.execute("DROP TRIGGER reject_brand_sound");
            context.getBean(AuthenticationService.class).logout();
            var publicLogo=service.applicationLogo();assertThat(publicLogo.image()).isEqualTo(saved.logo());
            byte[] copy=publicLogo.image();copy[0]=0;assertThat(publicLogo.image()).isEqualTo(saved.logo());
            assertThatThrownBy(service::institutionalIdentity).isInstanceOf(IllegalStateException.class);
            TestSupport.loginDeveloper(context);service.save(service.sessionStamp(),saved.revision(),data(Map.of()),null);
            assertThat(events).hasSize(2);assertThat(events.getLast().image()).isNull();assertThat(service.applicationLogo().image()).isNull();
        }
    }
    @Test void soundPreferencesAreAtomicRevisionProtectedAndSurviveRestart(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);
            var initial=service.load(service.sessionStamp());assertThat(initial.sound()).isEqualTo(SoundPreferences.DEFAULT);
            var saved=service.save(service.sessionStamp(),initial.revision(),data(Map.of()),null,50,new SoundPreferences(false,23));
            assertThat(saved.sound()).isEqualTo(new SoundPreferences(false,23));
            assertThatThrownBy(()->service.save(service.sessionStamp(),initial.revision(),data(Map.of()),null,50,new SoundPreferences(true,90))).hasMessageContaining("outra tela");
            assertThat(service.load(service.sessionStamp()).sound()).isEqualTo(saved.sound());
        }
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);
            assertThat(service.load(service.sessionStamp()).sound()).isEqualTo(new SoundPreferences(false,23));
            context.getBean(AuthenticationService.class).logout();
            assertThatThrownBy(()->service.testSound(service.sessionStamp(),SoundPreferences.DEFAULT)).isInstanceOf(RuntimeException.class);
        }
    }
    private Path logo() throws Exception {
        Path path=directory.resolve("logo.png");ImageIO.write(new BufferedImage(800,400,BufferedImage.TYPE_INT_ARGB),"png",path.toFile());return path;
    }
    @Test void createsSingleEmptyRecordSavesAllFieldsAndLogoAndSurvivesRestart() throws Exception {
        byte[] expectedLogo;
        var values=Map.ofEntries(Map.entry("name","Academia de teste"),Map.entry("tradeName","Nome fantasia"),Map.entry("legalName","Razão social de teste"),
            Map.entry("cnpj","11.222.333/0001-81"),Map.entry("foundedOn","2012-03-15"),Map.entry("responsible","Responsável"),Map.entry("postalCode","59000-000"),
            Map.entry("street","Rua de teste"),Map.entry("number","s/n"),Map.entry("complement","Sala 1"),Map.entry("neighborhood","Centro"),Map.entry("city","Natal"),
            Map.entry("state","RN"),Map.entry("phone","(84) 3333-1234"),Map.entry("whatsapp","+55 84 99999-1234"),Map.entry("email","contato@example.com"),
            Map.entry("website","https://example.com/contato?origem=site"),Map.entry("instagram","@academia.teste"),Map.entry("opensAt","22:00"),Map.entry("closesAt","06:00"),Map.entry("attendanceTarget","88.25"));
        var all=data(values);
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);var jdbc=context.getBean(JdbcTemplate.class);
            long stamp=service.sessionStamp();var initial=service.load(stamp);
            assertThat(initial.data().name()).isEmpty();assertThat(initial.logo()).isNull();assertThat(initial.updatedAt()).isNull();assertThat(initial.revision()).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM academy_settings",Integer.class)).isEqualTo(1);
            assertThatThrownBy(()->jdbc.update("INSERT INTO academy_settings(id) VALUES(2)")).isInstanceOf(DataAccessException.class);
            expectedLogo=service.prepareLogo(stamp,logo());
            var image=ImageIO.read(new java.io.ByteArrayInputStream(expectedLogo));assertThat(image.getWidth()).isEqualTo(512);assertThat(image.getHeight()).isEqualTo(256);
            assertThat(service.load(stamp).logo()).isNull();
            var saved=service.save(stamp,0,all,expectedLogo);
            assertThat(saved.data()).isEqualTo(all);assertThat(saved.logo()).isEqualTo(expectedLogo);assertThat(saved.revision()).isEqualTo(1);assertThat(saved.updatedAt()).isNotBlank();
            assertThat(service.institutionalIdentity().data()).isEqualTo(all);
            assertThat(service.institutionalIdentity().logo()).isEqualTo(expectedLogo);
            byte[] mutable=saved.logo();mutable[0]=0;assertThat(saved.logo()).isEqualTo(expectedLogo);
            assertThatThrownBy(()->service.save(stamp,0,data(Map.of()),null)).hasMessageContaining("outra tela");
        }
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);var loaded=service.load(service.sessionStamp());
            assertThat(loaded.data()).isEqualTo(all);assertThat(loaded.logo()).isEqualTo(expectedLogo);assertThat(loaded.revision()).isEqualTo(1);
            var cleared=service.save(service.sessionStamp(),loaded.revision(),data(Map.of("name",all.name(),"city",all.city())),null);
            assertThat(cleared.data().city()).isEqualTo("Natal");assertThat(cleared.data().phone()).isEmpty();assertThat(cleared.logo()).isNull();
        }
    }
    @Test void validatesOptionalFieldsAndKeepsOvernightOperation(){
        assertThat(AcademySettingsService.validate(data(Map.of()))).isEmpty();
        for(var valid:List.of(Map.of("cnpj","11222333000181"),Map.of("cnpj","12.ABC.345/01DE-35"),Map.of("cnpj","12abc34501de35"),Map.of("phone","+351 912 345 678"),Map.of("opensAt","22:00","closesAt","06:00"),
            Map.of("opensAt","00:00","closesAt","00:00"),Map.of("attendanceTarget","0"),Map.of("attendanceTarget","100"),Map.of("attendanceTarget","88,5")))
            assertThat(AcademySettingsService.validate(data(valid))).as(valid.toString()).isEmpty();
        for(var invalid:List.of(Map.of("name"," "),Map.of("email","nome@invalido"),Map.of("cnpj","11.222.333/0001-82"),Map.of("cnpj","12.ABC.345/01DE-36"),Map.of("cnpj","00000000000000"),
            Map.of("postalCode","590__-___"),Map.of("phone","(84) 99___-____"),Map.of("whatsapp","abc1234567"),Map.of("foundedOn","2026-02-30"),
            Map.of("foundedOn",LocalDate.now().plusDays(1).toString()),Map.of("state","XX"),Map.of("website","javascript:alert(1)"),Map.of("instagram","https://instagram.com/abc"),
            Map.of("opensAt","24:00","closesAt","06:00"),Map.of("closesAt","12:00"),Map.of("attendanceTarget","101"),Map.of("attendanceTarget","-1"),Map.of("attendanceTarget","0.123")))
            assertThat(AcademySettingsService.validate(data(invalid))).as(invalid.toString()).containsKey(
                invalid.size()>1?"opensAt":invalid.containsKey("closesAt")?"opensAt":invalid.keySet().iterator().next());
    }
    @Test void preservesDatabaseAndDraftRevisionWhenWritingFailsAndRejectsMalformedImages() throws Exception {
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var service=context.getBean(AcademySettingsService.class);long stamp=service.sessionStamp();var jdbc=context.getBean(JdbcTemplate.class);
            var before=service.save(stamp,0,data(Map.of()),service.prepareLogo(stamp,logo()));
            int users=jdbc.queryForObject("SELECT count(*) FROM app_user",Integer.class);
            String epoch=jdbc.queryForObject("SELECT known_since FROM academic_calendar_epoch",String.class);
            jdbc.execute("CREATE TRIGGER test_academy_failure BEFORE UPDATE ON academy_settings BEGIN SELECT RAISE(ABORT,'test failure'); END");
            assertThatThrownBy(()->service.save(stamp,before.revision(),data(Map.of("name","Não salvo")),null)).isInstanceOf(DataAccessException.class);
            var after=service.load(stamp);assertThat(after.data()).isEqualTo(before.data());assertThat(after.logo()).isEqualTo(before.logo());
            assertThat(after.revision()).isEqualTo(before.revision());assertThat(after.updatedAt()).isEqualTo(before.updatedAt());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user",Integer.class)).isEqualTo(users);
            assertThat(jdbc.queryForObject("SELECT known_since FROM academic_calendar_epoch",String.class)).isEqualTo(epoch);
            jdbc.execute("DROP TRIGGER test_academy_failure");
            assertThatThrownBy(()->service.save(stamp,before.revision(),data(Map.of()),new byte[]{1,2,3})).hasMessageContaining("imagem válida");
            Path bad=directory.resolve("invalid.png");Files.writeString(bad,"não é imagem");
            assertThatThrownBy(()->service.prepareLogo(stamp,bad)).hasMessageContaining("imagem válida");
            Path large=directory.resolve("large.png");Files.write(large,new byte[5*1024*1024+1]);
            assertThatThrownBy(()->service.prepareLogo(stamp,large)).hasMessageContaining("5 MB");
            assertThatThrownBy(()->service.save(stamp,before.revision(),data(Map.of("name","")),null)).hasMessageContaining("obrigatório");
        }
    }
    @ParameterizedTest @EnumSource(Role.class)
    void authorizesAdministrativeRolesAndRevalidatesSessions(Role role) throws Exception {
        try(var context=TestSupport.start(directory)){
            var users=context.getBean(UserRepository.class);long id=users.insert("settings-test","Pessoa de teste",TestSupport.HASH,role,true,null);
            var jdbc=context.getBean(JdbcTemplate.class);jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",id);
            var auth=context.getBean(AuthenticationService.class);auth.login("settings-test",TestSupport.PASSWORD);
            var service=context.getBean(AcademySettingsService.class);long stamp=service.sessionStamp();Path file=logo();
            if(role==Role.ADMIN||role==Role.DEVELOPER){
                var saved=service.save(stamp,service.load(stamp).revision(),data(Map.of()),null);assertThat(saved.revision()).isEqualTo(1);
                jdbc.update("UPDATE app_user SET must_change_password=1 WHERE id=?",id);
                assertThatThrownBy(()->service.save(stamp,1,data(Map.of()),null)).isInstanceOf(SecurityException.class);
                jdbc.update("UPDATE app_user SET must_change_password=0,role='STUDENT' WHERE id=?",id);
                assertThatThrownBy(()->service.save(stamp,1,data(Map.of()),null)).isInstanceOf(SecurityException.class);
            }else{
                assertThatThrownBy(()->service.load(stamp)).isInstanceOf(SecurityException.class);
                assertThatThrownBy(()->service.save(stamp,0,data(Map.of()),null)).isInstanceOf(SecurityException.class);
                assertThatThrownBy(()->service.prepareLogo(stamp,file)).isInstanceOf(SecurityException.class);
            }
            auth.logout();TestSupport.loginDeveloper(context);
            assertThatThrownBy(()->service.save(stamp,0,data(Map.of()),null)).isInstanceOf(SecurityException.class);
        }
    }
}
