package br.com.wadahouse.service;

import br.com.wadahouse.model.SoundEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Feedback must never change the outcome of the operation that produced it. */
@Component
public class OperationFeedback {
    private final ApplicationEventPublisher publisher;
    public OperationFeedback(ApplicationEventPublisher publisher){this.publisher=publisher;}
    public record EnrollmentStarted(){ }
    public void beginEnrollment(){try{publisher.publishEvent(new EnrollmentStarted());}catch(RuntimeException | LinkageError failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Áudio indisponível; cadastro preservado.");}}
    public void emit(SoundEvent event){
        try{publisher.publishEvent(event);}
        catch(RuntimeException | LinkageError failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Sinalização sonora indisponível; operação preservada.");}
    }
}
