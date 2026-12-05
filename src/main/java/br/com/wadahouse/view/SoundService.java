package br.com.wadahouse.view;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.AcademySettingsRepository;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import javafx.scene.media.AudioClip;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Optional JavaFX audio adapter. All loading and playback is isolated from operation threads. */
@Component
public final class SoundService {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(SoundService.class);
    private static final Map<SoundEvent,String> FILES=Map.ofEntries(
        Map.entry(SoundEvent.ATTENDANCE_SUCCESS,"attendance-success.wav"),
        Map.entry(SoundEvent.ATTENDANCE_DUPLICATE,"attendance-duplicate.wav"),
        Map.entry(SoundEvent.ATTENDANCE_ERROR,"attendance-error.mp3"),
        Map.entry(SoundEvent.ATTENDANCE_PENDING,"attendance-pending.mp3"),
        Map.entry(SoundEvent.FINGERPRINT_UNKNOWN,"fingerprint-unknown.mp3"),
        Map.entry(SoundEvent.FINGERPRINT_UNLINKED,"fingerprint-unlinked.mp3"),
        Map.entry(SoundEvent.NO_ELIGIBLE_CLASS,"no-eligible-class.mp3"),
        Map.entry(SoundEvent.READER_DISCONNECTED,"reader-disconnected.mp3"),
        Map.entry(SoundEvent.READER_RECONNECTED,"reader-reconnected.wav"),
        Map.entry(SoundEvent.ENROLLMENT_SUCCESS,"enrollment-success.mp3"),
        Map.entry(SoundEvent.ENROLLMENT_ERROR,"enrollment-error.mp3"),
        Map.entry(SoundEvent.ENROLLMENT_CAPTURE_SUCCESS,"enrollment-capture-success.mp3"),
        Map.entry(SoundEvent.ENROLLMENT_CAPTURE_ERROR,"enrollment-capture-error.mp3"));
    interface Clip { void play(double volume); void stop(); }
    interface Loader { Clip load(String resource); }
    private final Loader loader;
    private final Map<SoundEvent,Optional<Clip>> cache=new EnumMap<>(SoundEvent.class);
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(1),r->{var t=new Thread(r,"sound-effects");t.setDaemon(true);return t;},new ThreadPoolExecutor.DiscardOldestPolicy());
    private volatile SoundPreferences preferences;
    private volatile boolean closed;
    private Clip playing;
    private volatile long captureRequested;
    private long capturePlayed, captureStarted;

    @org.springframework.beans.factory.annotation.Autowired
    public SoundService(AcademySettingsRepository repository){this(repository.read().sound(),resource->{
        var url=SoundService.class.getResource(resource);
        if(url==null)throw new IllegalArgumentException("Recurso ausente: "+resource);
        var clip=new AudioClip(mediaSource(url.toExternalForm()));
        return new Clip(){public void play(double volume){clip.play(volume);}public void stop(){clip.stop();}};
    });}
    SoundService(SoundPreferences preferences,Loader loader){this.preferences=preferences;this.loader=loader;}
    public static String resource(SoundEvent event){return "/sounds/"+FILES.get(event);}
    /** JavaFX 21 accepts jar:file, but does not understand Spring Boot's nested protocol.
     * These assets live in the outer archive's BOOT-INF/classes, so a standard JAR URL
     * addresses the same classpath bytes directly, without extracting or converting audio. */
    static String mediaSource(String source){
        String prefix="jar:nested:";
        if(!source.startsWith(prefix))return source;
        int boundary=source.indexOf("/!",prefix.length());
        if(boundary<0)throw new IllegalArgumentException("Recurso de áudio empacotado inválido.");
        return "jar:file:"+source.substring(prefix.length(),boundary)+"!/"
            +source.substring(boundary+2).replace("/!/","/");
    }
    @EventListener public void saved(SoundPreferences.Saved saved){
        preferences=saved.preferences();
        if(!preferences.enabled() || preferences.volume()==0)enqueue(()->{if(playing!=null)playing.stop();});
    }
    @EventListener public void preview(SoundPreferences.Preview preview){play(SoundEvent.ATTENDANCE_SUCCESS,preview.preferences());}
    @EventListener public void enrollmentStarted(br.com.wadahouse.service.OperationFeedback.EnrollmentStarted started){captureRequested=0;}
    @EventListener public void play(SoundEvent event){play(event,null);}
    private void play(SoundEvent event,SoundPreferences draft){
        if(event==SoundEvent.ENROLLMENT_CAPTURE_SUCCESS)captureRequested=System.nanoTime();
        long requested=captureRequested;
        enqueue(()->{
            var options=draft==null?preferences:draft;
            if(!options.enabled() || options.volume()==0)return;
            // A final outcome must not erase D's accepted-capture event in the one-slot queue.
            // Only the audio worker waits; biometric/persistence threads remain free.
            if(event==SoundEvent.ENROLLMENT_SUCCESS && requested!=0){
                if(capturePlayed<requested){playClip(SoundEvent.ENROLLMENT_CAPTURE_SUCCESS,options);capturePlayed=requested;captureStarted=System.nanoTime();}
                long remaining=700-TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-captureStarted);
                if(remaining>0)try{Thread.sleep(remaining);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}
                if(closed || !preferences.enabled() || preferences.volume()==0)return;
                captureRequested=0;
            }
            playClip(event,options);
            if(event==SoundEvent.ENROLLMENT_CAPTURE_SUCCESS){capturePlayed=requested;captureStarted=System.nanoTime();}
            if(event==SoundEvent.ENROLLMENT_ERROR)captureRequested=0;
        });
    }
    private void playClip(SoundEvent event,SoundPreferences options){
            var clip=cache.computeIfAbsent(event,key->{
                try{return Optional.of(loader.load(resource(key)));}
                catch(RuntimeException | LinkageError failure){log.warn("Efeito sonoro indisponível: {} ({})",resource(key),failure.toString());return Optional.empty();}
            });
            if(clip.isEmpty())return;
            // Latest outcome replaces the previous clip; the queue never grows with repeated readings.
            if(playing!=null)playing.stop();
            playing=clip.get();playing.play(options.volume()/100.0);
    }
    private void enqueue(Runnable action){
        if(closed)return;
        try{worker.execute(()->{try{action.run();}catch(RuntimeException | LinkageError failure){log.warn("Falha de áudio; operação preservada: {}",failure.toString());}});}
        catch(RuntimeException failure){log.warn("Áudio indisponível; operação preservada.");}
    }
    @PreDestroy public void close(){closed=true;worker.getQueue().clear();try{worker.execute(()->{try{if(playing!=null)playing.stop();}catch(RuntimeException | LinkageError ignored){log.debug("Áudio já indisponível no encerramento.");}});}finally{worker.shutdown();}}
}
