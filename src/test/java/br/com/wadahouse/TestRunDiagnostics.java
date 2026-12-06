package br.com.wadahouse;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.extension.*;

/** One report for the JVM. Surefire remains responsible for test results and class durations. */
public final class TestRunDiagnostics implements BeforeAllCallback {
    static final AtomicInteger serviceOpened=new AtomicInteger(),serviceClosed=new AtomicInteger();
    static final AtomicInteger bootAttempts=new AtomicInteger(),bootReady=new AtomicInteger(),bootFailed=new AtomicInteger(),bootClosed=new AtomicInteger();
    @Override public void beforeAll(ExtensionContext context){context.getRoot().getStore(ExtensionContext.Namespace.create(getClass()))
        .getOrComputeIfAbsent("summary",key->new Summary());}
    private static final class Summary implements ExtensionContext.Store.CloseableResource {
        private final long started=System.nanoTime();
        @Override public void close() throws Exception {
            long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
            while(!workers().isEmpty()&&System.nanoTime()<end)Thread.sleep(10);
            String metrics="service_contexts="+serviceOpened+", service_closed="+serviceClosed+", boot_attempts="+bootAttempts+
                ", boot_ready="+bootReady+", boot_failed="+bootFailed+", boot_closed="+bootClosed+", remaining_workers="+workers().size()+
                ", elapsed_seconds="+java.util.concurrent.TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-started);
            System.out.println("Test infrastructure: "+metrics);
            java.nio.file.Files.createDirectories(java.nio.file.Path.of("target"));
            java.nio.file.Files.writeString(java.nio.file.Path.of("target/test-infrastructure-metrics.txt"),metrics+"\n");
            if(!workers().isEmpty())java.nio.file.Files.writeString(java.nio.file.Path.of("target/test-remaining-workers.txt"),TestTasks.threadDump());
            if(serviceOpened.get()!=serviceClosed.get())throw new AssertionError("Contexto isolado não foi encerrado: "+metrics);
            if(!workers().isEmpty())throw new AssertionError("Threads de teste/biometria ainda ativas: "+workers()+". Consulte target/test-remaining-workers.txt");
        }
        private static java.util.List<String> workers(){return Thread.getAllStackTraces().keySet().stream().filter(Thread::isAlive).map(Thread::getName)
            .filter(n->n.startsWith("test-async-operation")||n.equals("biometric-attendance-monitor")||n.startsWith("attendance-automation-")||n.startsWith("idbio-operation")||n.startsWith("idbio-cancel")||n.startsWith("sound-effects"))
            .sorted().toList();}
    }
}
