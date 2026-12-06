package br.com.wadahouse;

import org.springframework.boot.*;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextClosedEvent;

/** Counts actual Boot launches, including expected startup failures, independently of log level. */
public final class TestBootListener implements SpringApplicationRunListener {
    public TestBootListener(SpringApplication application,String[] args){TestRunDiagnostics.bootAttempts.incrementAndGet();}
    @Override public void contextPrepared(ConfigurableApplicationContext context){context.addApplicationListener(event->{
        if(event instanceof ContextClosedEvent closed&&closed.getApplicationContext()==context)TestRunDiagnostics.bootClosed.incrementAndGet();
    });}
    @Override public void ready(ConfigurableApplicationContext context,java.time.Duration elapsed){TestRunDiagnostics.bootReady.incrementAndGet();}
    @Override public void failed(ConfigurableApplicationContext context,Throwable failure){TestRunDiagnostics.bootFailed.incrementAndGet();}
}
