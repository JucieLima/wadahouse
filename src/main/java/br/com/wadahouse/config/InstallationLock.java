package br.com.wadahouse.config;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;

/** An OS lock, owned by StoragePaths before database/reader initialization. Also used by console tools. */
public final class InstallationLock implements AutoCloseable {
    public enum Reason { BUSY, PERMISSION, STORAGE }
    public static final class Failure extends IllegalStateException {
        private final Reason reason;
        Failure(Reason reason, Path file, Throwable cause) {
            super(switch(reason) {
                case BUSY -> "A instalação está em uso. Feche o WadaHouse e outros diagnósticos antes de continuar.";
                case PERMISSION -> "Sem permissão para bloquear a instalação. Solicite acesso de modificação ao diretório de dados; preserve seus arquivos.";
                case STORAGE -> "Não foi possível abrir o bloqueio da instalação. Confira o diretório de dados e solicite suporte; não exclua arquivos de bloqueio.";
            } + " Arquivo: " + file, cause);
            this.reason=reason;
        }
        public Reason reason(){return reason;}
    }
    private final FileChannel channel;
    private final FileLock lock;
    public InstallationLock(Path directory){this(directory,"biometric-installation.lock");}
    public InstallationLock(Path directory,String fileName) {
        Path file=directory.resolve(fileName);
        FileChannel opened=null;
        try {
            opened=FileChannel.open(file,StandardOpenOption.CREATE,StandardOpenOption.WRITE);
            FileLock acquired=opened.tryLock();
            if(acquired==null)throw new Failure(Reason.BUSY,file,null);
            channel=opened;lock=acquired;
        }catch(Exception failure){
            if(opened!=null)try{opened.close();}catch(IOException close){failure.addSuppressed(close);}
            if(failure instanceof Failure known)throw known;
            throw new Failure(failure instanceof OverlappingFileLockException?Reason.BUSY:
                failure instanceof AccessDeniedException || failure instanceof SecurityException?Reason.PERMISSION:Reason.STORAGE,file,failure);
        }
    }
    @Override public synchronized void close() throws IOException {
        try{if(lock.isValid())lock.release();}finally{channel.close();}
    }
}
