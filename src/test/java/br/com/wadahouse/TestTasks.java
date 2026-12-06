package br.com.wadahouse;

import java.util.concurrent.*;
import java.util.function.Supplier;

/** Each test owns its async work. No stranded common-pool work can enter the next fixture. */
final class TestTasks implements AutoCloseable {
    private final ExecutorService executor=Executors.newFixedThreadPool(2,r->{
        var thread=new Thread(r,"test-async-operation");thread.setDaemon(true);return thread;
    });
    <T> CompletableFuture<T> submit(Supplier<T> action){return CompletableFuture.supplyAsync(action,executor);}
    <T> Future<T> call(Callable<T> action){return executor.submit(action);}
    @Override public void close(){
        executor.shutdown();
        try{
            if(!executor.awaitTermination(5,TimeUnit.SECONDS)){
                executor.shutdownNow();
                throw new AssertionError("Operação assíncrona não terminou após a liberação dos mocks:\n"+threadDump());
            }
        }catch(InterruptedException e){executor.shutdownNow();Thread.currentThread().interrupt();throw new AssertionError("Encerramento dos trabalhos do teste interrompido",e);}
    }
    static String threadDump(){return java.util.Arrays.stream(java.lang.management.ManagementFactory.getThreadMXBean().dumpAllThreads(true,true))
        .map(Object::toString).collect(java.util.stream.Collectors.joining("\n"));}
}
