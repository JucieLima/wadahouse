package br.com.wadahouse.service.biometric;

import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Keeps administrative functions available when the optional external SDK cannot be linked. */
public final class UnavailableBiometricReader implements BiometricReader {
    private <T> CompletableFuture<T> unavailable(){
        return CompletableFuture.failedFuture(new BiometricException(BiometricException.Reason.UNAVAILABLE,
            "carregar SDK x64; execute Diagnose-Biometrics.ps1. Administração disponível", "SDK_ABSENT_OR_INCOMPATIBLE"));
    }
    public CompletableFuture<Void> initialize(){return unavailable();}
    public CompletableFuture<Information> information(){return unavailable();}
    public CompletableFuture<Set<Long>> templateIds(){return unavailable();}
    public CompletableFuture<Void> enroll(long id){return unavailable();}
    public CompletableFuture<Void> deleteTemplate(long id){return unavailable();}
    public CompletableFuture<OptionalLong> identify(){return unavailable();}
    public CompletableFuture<Void> cancelCapture(){return CompletableFuture.completedFuture(null);}
    public CompletableFuture<Void> disconnect(){return CompletableFuture.completedFuture(null);}
    public CompletableFuture<Void> closeAsync(){return CompletableFuture.completedFuture(null);}
    public void close(){}
}
