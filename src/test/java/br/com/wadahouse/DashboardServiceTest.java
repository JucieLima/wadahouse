package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DashboardServiceTest {
    @TempDir Path directory;
    @Test void aggregatesRealRecordsWithoutWritingOrInferringSessions(){
        try(var context=TestSupport.start(directory)){
            var f=new DashboardFixture(context);var repo=spy(new DashboardRepository(f.jdbc));var service=f.service(repo);
            var before=f.jdbc.queryForList("SELECT id,revision,status,session_date FROM training_session ORDER BY id");
            long lock=f.jdbc.queryForObject("SELECT revision FROM academic_write_lock",Long.class);
            long events=f.jdbc.queryForObject("SELECT count(*) FROM training_session_event",Long.class);
            var d=service.load(service.sessionStamp(),30);
            assertThat(d.institution()).isEqualTo("Academia dos testes do painel");assertThat(d.userName()).isEqualTo("Juciê Lima");
            assertThat(d.activeStudents()).isEqualTo(12);assertThat(d.activeClasses()).isEqualTo(2);assertThat(d.activeSchedules()).isEqualTo(3);
            assertThat(d.agenda()).hasSize(7);assertThat(d.agenda()).extracting(a->a.start()).isSorted();
            assertThat(d.agenda()).filteredOn(a->a.id()==f.scheduled).singleElement().satisfies(a->assertThat(a.status()).isEqualTo(TrainingSession.Status.SCHEDULED));
            assertThat(d.agenda()).filteredOn(a->a.id()==f.cancelled).singleElement().satisfies(a->assertThat(a.status()).isEqualTo(TrainingSession.Status.CANCELLED));
            assertThat(d.agenda()).extracting(a->a.id()).contains(f.replacement,f.moved);
            assertThat(d.presences()).isEqualTo(5);assertThat(d.daily()).filteredOn(p->p.date().equals(f.today)).singleElement().satisfies(p->assertThat(p.count()).isEqualTo(3));
            assertThat(d.daily()).filteredOn(p->p.date().equals(f.today.minusDays(1))).singleElement().satisfies(p->assertThat(p.count()).isEqualTo(1));
            assertThat(d.belts()).hasSize(12);assertThat(d.belts()).anyMatch(b->b.belt()==Belt.GRAY).anyMatch(b->b.belt()==Belt.ORANGE).anyMatch(b->b.belt()==null);
            assertThat(d.belts().stream().mapToLong(b->b.count()).sum()).isEqualTo(12);
            assertThat(d.belts().stream().mapToDouble(b->b.percentage()).sum()).isCloseTo(100,within(0.0001));
            assertThat(d.activities()).hasSize(6);assertThat(d.activities()).allMatch(a->a.sessionId()>0);
            verify(repo,times(1)).students(false,null);verify(repo,times(1)).classes(null);verify(repo,times(1)).agenda(f.today,null);
            verify(repo,times(1)).presences(any(),any(),anyString(),isNull());verify(repo,times(1)).activities(null);
            assertThat(f.jdbc.queryForList("SELECT id,revision,status,session_date FROM training_session ORDER BY id")).isEqualTo(before);
            assertThat(f.jdbc.queryForObject("SELECT revision FROM academic_write_lock",Long.class)).isEqualTo(lock);
            assertThat(f.jdbc.queryForObject("SELECT count(*) FROM training_session_event",Long.class)).isEqualTo(events);
        }
    }
    @Test void distinguishesKnownZeroUnknownHistoryAndExplicitHistoricalRecords(){
        try(var context=TestSupport.start(directory)){
            var f=new DashboardFixture(context);var service=f.service();long stamp=service.sessionStamp();
            var seven=service.load(stamp,7);assertThat(seven.daily()).hasSize(7);assertThat(seven.presences()).isEqualTo(4);
            assertThat(seven.daily()).filteredOn(p->p.date().equals(f.today.minusDays(6))).singleElement().satisfies(p->assertThat(p.count()).isNull());
            assertThat(seven.daily()).filteredOn(p->p.date().equals(f.today.minusDays(3))).singleElement().satisfies(p->assertThat(p.count()).isZero());
            var thirty=service.load(stamp,30);assertThat(thirty.daily()).hasSize(30);assertThat(thirty.presences()).isEqualTo(5);
            assertThat(thirty.daily()).filteredOn(p->p.date().equals(f.today.minusDays(10))).singleElement().satisfies(p->assertThat(p.count()).isEqualTo(1));
            assertThat(service.load(stamp,90).daily()).hasSize(90);
            assertThatThrownBy(()->service.load(stamp,14)).hasMessageContaining("7, 30 ou 90");
        }
    }
    @Test void emptyDatabaseAndAcademicZoneRemainExplicit(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);var actual=context.getBean(AcademicTime.class);
            var clock=new AcademicTime("America/Fortaleza"){@Override public Instant now(){return actual.today().plusDays(1).atTime(1,30).toInstant(ZoneOffset.UTC);}};
            var service=new DashboardService(context.getBean(SessionService.class),context.getBean(AuthorizationService.class),context.getBean(DashboardRepository.class),
                context.getBean(AcademySettingsService.class),context.getBean(AcademicProgramRepository.class),clock,context.getBean(PlatformTransactionManager.class));
            var d=service.load(service.sessionStamp(),7);
            assertThat(d.today()).isEqualTo(actual.today());assertThat(d.institution()).isEqualTo("WadaHouse");
            assertThat(d.activeStudents()).isZero();assertThat(d.activeClasses()).isZero();assertThat(d.activeSchedules()).isZero();assertThat(d.presences()).isZero();
            assertThat(d.belts()).isEmpty();assertThat(d.agenda()).isEmpty();assertThat(d.activities()).isEmpty();
        }
    }
    @ParameterizedTest @EnumSource(Role.class)
    void enforcesEachRoleScopeWithoutConsultingRestrictedSections(Role role){
        try(var context=TestSupport.start(directory)){
            var f=new DashboardFixture(context);var users=context.getBean(UserRepository.class);String login;
            if(role==Role.TEACHER)login="dashboard-teacher";
            else{login="dashboard-role";long id=users.insert(login,"Titular do painel",TestSupport.HASH,role,true,role==Role.STUDENT?f.ownStudent:null);f.jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",id);}
            var auth=context.getBean(AuthenticationService.class);auth.login(login,TestSupport.PASSWORD);
            var repository=spy(new DashboardRepository(f.jdbc));var service=f.service(repository);var d=service.load(service.sessionStamp(),30);
            if(role==Role.STUDENT){
                assertThat(d.personal()).isTrue();assertThat(d.activeStudents()).isEqualTo(1);assertThat(d.belts()).singleElement().satisfies(b->assertThat(b.percentage()).isEqualTo(100));
                assertThat(d.activeClasses()).isNull();assertThat(d.presences()).isNull();assertThat(d.agenda()).isEmpty();assertThat(d.daily()).isEmpty();assertThat(d.activities()).isEmpty();
                verify(repository,never()).classes(any());verify(repository,never()).agenda(any(),any());verify(repository,never()).presences(any(),any(),any(),any());verify(repository,never()).activities(any());
                f.jdbc.update("UPDATE app_user SET student_id=NULL WHERE username=?",login);assertThat(service.load(service.sessionStamp(),7).activeStudents()).isZero();
            }else if(role==Role.TEACHER){
                assertThat(d.activeClasses()).isEqualTo(1);assertThat(d.activeSchedules()).isEqualTo(2);assertThat(d.activeStudents()).isEqualTo(12);assertThat(d.presences()).isEqualTo(4);
                assertThat(d.agenda()).hasSize(5).allMatch(a->a.className().equals("Turma do painel"));
                assertThat(d.activities()).allMatch(a->a.className().equals("Turma do painel"));assertThat(d.can(Permission.MANAGE_ACADEMY_SETTINGS)).isFalse();
            }else{assertThat(d.activeClasses()).isEqualTo(2);assertThat(d.presences()).isEqualTo(5);assertThat(d.can(Permission.MANAGE_ACADEMY_SETTINGS)).isTrue();}
            f.jdbc.update("UPDATE app_user SET must_change_password=1 WHERE username=?",login);
            assertThatThrownBy(()->service.load(service.sessionStamp(),30)).isInstanceOf(SecurityException.class);
        }
    }
    @Test void queryFailuresNeverReturnZeroAndOldSessionsCannotReceiveSnapshots() throws Exception {
        try(var context=TestSupport.start(directory)){
            var f=new DashboardFixture(context);var repository=spy(new DashboardRepository(f.jdbc));var service=f.service(repository);
            doThrow(new DataAccessResourceFailureException("detalhe interno sintético")).when(repository).agenda(any(),any());
            assertThatThrownBy(()->service.load(service.sessionStamp(),30)).isInstanceOf(DataAccessResourceFailureException.class);
            doCallRealMethod().when(repository).agenda(any(),any());
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            doAnswer(invocation->{entered.countDown();if(!release.await(20,TimeUnit.SECONDS))throw new AssertionError("Sem liberação do teste");return invocation.callRealMethod();}).when(repository).students(anyBoolean(),any());
            long stamp=service.sessionStamp();var executor=Executors.newSingleThreadExecutor();
            try{
                var future=executor.submit(()->service.load(stamp,30));assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();
                context.getBean(AuthenticationService.class).logout();release.countDown();
                assertThatThrownBy(()->future.get(20,TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class).hasCauseInstanceOf(SecurityException.class);
                TestSupport.loginDeveloper(context);assertThatThrownBy(()->service.load(stamp,30)).isInstanceOf(SecurityException.class);
            }finally{release.countDown();executor.shutdownNow();}
        }
    }
}
