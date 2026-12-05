package br.com.wadahouse;
import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
class BiometricNotificationServiceTest {
    @Test void presentationClassifiesKnownCancellationWithoutRewritingHistoricalFailure(){
        var old=new BiometricNotificationRepository.Notification(1,Instant.now(),"Falha na operação","Captura cancelada","Captura cancelada. ERROR_CAPTURE_CANCELED");
        assertThat(BiometricNotificationService.category(old)).isEqualTo(BiometricNotificationService.Category.CANCELED);
        assertThat(old.type()).isEqualTo("Falha na operação");
        assertThat(BiometricNotificationService.category(new BiometricNotificationRepository.Notification(2,Instant.now(),"Falha na operação","Erro de comunicação","ERROR_COMM_USB"))).isEqualTo(BiometricNotificationService.Category.FAILED);
        assertThat(BiometricNotificationService.category(new BiometricNotificationRepository.Notification(3,Instant.now(),"Cadastro pendente","Conferir ID","REVIEW_REQUIRED"))).isEqualTo(BiometricNotificationService.Category.PENDING);
        assertThat(BiometricNotificationService.category(new BiometricNotificationRepository.Notification(4,Instant.now(),"Cadastro pendente","Conferir ID","REVIEW_REQUIRED ERROR_CAPTURE_CANCELED"))).isEqualTo(BiometricNotificationService.Category.PENDING);
    }
    @TempDir Path directory;
    @Test void clearsOnlyInboxAndKeepsRecoveryAuditAssociationsAndNewOccurrences(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);
            var service=context.getBean(BiometricNotificationService.class);var biometrics=context.getBean(StudentBiometricRepository.class);
            var student=context.getBean(StudentService.class).save(new Student(null,"Aluno preservado","","",null,null,null,true));
            long actor=context.getBean(AuthorizationService.class).currentUser().id();
            biometrics.insert(new StudentBiometric("association",student.id(),"MOCK",900001,"Indicador",Instant.now()));
            biometrics.operation("pending",student.id(),actor,"MOCK",900002,"ENROLL","REVIEW_REQUIRED");
            var pending=service.list().getFirst();assertThat(pending.details()).contains("900002","pending");
            service.dismiss(pending.id());assertThat(service.list()).isEmpty();
            service.add("Operação concluída","Vínculo conferido");long through=service.list().getFirst().id();
            service.add("Nova ocorrência","Não deve ser apagada por confirmação anterior");service.clear(through);
            assertThat(service.list()).singleElement().extracting(BiometricNotificationRepository.Notification::type).isEqualTo("Nova ocorrência");
            assertThat(biometrics.forStudent(student.id())).hasSize(1);assertThat(biometrics.pending()).hasSize(1);
            assertThat(context.getBean(StudentService.class).search("Aluno preservado",true)).hasSize(1);
            var jdbc=context.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM biometric_operation",Integer.class)).isEqualTo(1);
            jdbc.update("UPDATE app_user SET role='TEACHER' WHERE id=?",actor);
            assertThatThrownBy(service::list).isInstanceOf(SecurityException.class);
            assertThatThrownBy(()->service.clear(Long.MAX_VALUE)).isInstanceOf(SecurityException.class);
        }
    }
}
