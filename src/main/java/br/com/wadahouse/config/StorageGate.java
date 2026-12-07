package br.com.wadahouse.config;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** Connections and configuration writes share this short, process-local snapshot boundary. */
public final class StorageGate {
    private static final ReentrantReadWriteLock LOCK=new ReentrantReadWriteLock(true);
    private StorageGate(){}
    public interface Lease extends AutoCloseable { @Override void close(); }
    public static Lease read(){LOCK.readLock().lock();return LOCK.readLock()::unlock;}
    public static Lease snapshot(){
        try{if(!LOCK.writeLock().tryLock(30,TimeUnit.SECONDS))throw new IllegalStateException("Há operações de dados em andamento. Aguarde e tente criar o backup novamente.");}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Backup interrompido antes do snapshot.");}
        return LOCK.writeLock()::unlock;
    }
}
