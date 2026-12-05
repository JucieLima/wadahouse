package br.com.wadahouse.service.biometric;

import java.util.function.Consumer;

/** One enrollment's operator interaction. No JavaFX, native calls or extra executor. */
public final class EnrollmentSession {
    public enum Stage { WAITING, CONVENTIONAL, PRESENT, CAPTURING, ACCEPTED, REJECTED, REMOVE, MATCHING, MERGING, VALIDATING, SAVING, COMPLETE, FAILED }
    public record Progress(Stage stage,int accepted,String message,boolean decision,boolean critical) { }
    public static final class Restart extends RuntimeException { }
    private final Consumer<Progress> listener;
    private boolean waiting,canceled,critical;
    private int decision;
    private String retryNotice="";
    public EnrollmentSession(Consumer<Progress> listener){this.listener=listener;}
    public void publish(Stage stage,int accepted,String message){publish(stage,accepted,message,false);}
    private void publish(Stage stage,int accepted,String message,boolean decide){
        if(stage==Stage.REJECTED)retryNotice=message;
        try{listener.accept(new Progress(stage,accepted,message,decide,critical));}
        catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Atualização de cadastro indisponível; conteúdo biométrico omitido.");cancel();}
    }
    public void prompt(Stage stage,int accepted,String message,Runnable validate){
        synchronized(this){waiting=true;decision=0;}
        String notice=retryNotice;retryNotice="";
        publish(stage,accepted,notice.isEmpty()?message:notice+" "+message,true);
        try{
            for(;;){
                validate.run();
                synchronized(this){
                    checkCanceled();
                    if(decision==2)throw new Restart();
                    if(decision==1)return;
                    try{wait(100);}catch(InterruptedException e){Thread.currentThread().interrupt();cancel();checkCanceled();}
                }
            }
        }finally{synchronized(this){waiting=false;}}
    }
    public synchronized void proceed(){if(waiting && !critical){decision=1;notifyAll();}}
    public synchronized void restart(){if(waiting && !critical){decision=2;notifyAll();}}
    public synchronized void cancel(){if(!critical){canceled=true;notifyAll();}}
    public synchronized void checkCanceled(){if(canceled)throw new BiometricException(BiometricException.Reason.CANCELED,"cadastrar","CANCEL_REQUESTED");}
    public synchronized void beginPersistence(){checkCanceled();critical=true;waiting=false;}
    public synchronized boolean critical(){return critical;}
}
