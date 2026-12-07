package br.com.wadahouse;

import br.com.wadahouse.service.biometric.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongFunction;
import static org.mockito.Mockito.*;

/** Four-capture fixtures for pre-existing persistence/concurrency tests; no native enrollment fallback. */
final class ManagedReaderFixture {
    private ManagedReaderFixture(){}
    static String content(String value){return Base64.getEncoder().encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    static void configure(BiometricReader reader,AtomicReference<String> candidate,LongFunction<String> contents){
        when(reader.supportsManagedEnrollment()).thenReturn(true);when(reader.sensorFree()).thenReturn(CompletableFuture.completedFuture(true));
        when(reader.captureSample()).thenAnswer(i->CompletableFuture.completedFuture(new BiometricReader.Sample(candidate.get(),80)));
        when(reader.matches(anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(Objects.equals(i.getArgument(0),i.getArgument(1))));
        when(reader.merge(anyString(),anyString(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(i.getArgument(0)));
        when(reader.exportTemplate(anyLong())).thenAnswer(i->CompletableFuture.completedFuture(contents.apply(i.getArgument(0))));
        when(reader.matchesById(anyLong(),anyString())).thenAnswer(i->CompletableFuture.completedFuture(Objects.equals(contents.apply(i.getArgument(0)),i.getArgument(1))));
    }
    static EnrollmentSession interaction(){var reference=new AtomicReference<EnrollmentSession>();reference.set(new EnrollmentSession(p->{if(p.decision())reference.get().proceed();}));return reference.get();}
}
