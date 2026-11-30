package br.com.wadahouse.config;

import java.nio.channels.*;
import java.nio.file.*;
import org.springframework.stereotype.Component;

/** Cross-process exclusion: console diagnostics require the application to be closed. */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="wadahouse.biometric.enabled",havingValue="true")
public final class InstallationLock implements AutoCloseable {
    private final FileChannel channel;
    private final FileLock lock;
    public InstallationLock(Path dataDirectory) {
        try {
            channel=FileChannel.open(dataDirectory.resolve("biometric-installation.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
            FileLock acquired;
            try { acquired=channel.tryLock(); } catch(Exception e) { channel.close();throw e; }
            if(acquired==null) { channel.close();throw new IllegalStateException(); }
            lock=acquired;
        } catch(Exception e) { throw new IllegalStateException("A instalação está em uso. Feche o WadaHouse e outros diagnósticos antes de continuar."); }
    }
    @jakarta.annotation.PreDestroy @Override public void close() throws java.io.IOException { lock.release();channel.close(); }
}
