package br.com.wadahouse.view;

import br.com.wadahouse.model.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SoundServiceTest {
    @Test void independentAcceptanceIsAudibleBeforeImmediateEnrollmentConclusion() throws Exception {
        var plays=new LinkedBlockingQueue<String>();
        var sound=new SoundService(SoundPreferences.DEFAULT,r->new SoundService.Clip(){public void play(double v){plays.add(r+":"+System.nanoTime());}public void stop(){}});
        try{
            sound.play(SoundEvent.ENROLLMENT_CAPTURE_SUCCESS);sound.play(SoundEvent.ENROLLMENT_SUCCESS);
            String first=plays.poll(3,TimeUnit.SECONDS),second=plays.poll(3,TimeUnit.SECONDS);
            assertThat(first).contains("enrollment-capture-success.mp3");assertThat(second).contains("enrollment-success.mp3");
            assertThat(Long.parseLong(second.substring(second.lastIndexOf(':')+1))-Long.parseLong(first.substring(first.lastIndexOf(':')+1))).isGreaterThanOrEqualTo(TimeUnit.MILLISECONDS.toNanos(650));
            sound.enrollmentStarted(new br.com.wadahouse.service.OperationFeedback.EnrollmentStarted());
            sound.play(SoundEvent.ENROLLMENT_SUCCESS);assertThat(plays.poll(3,TimeUnit.SECONDS)).contains("enrollment-success.mp3");
        }finally{sound.close();}
    }
    @Test void adaptsSpringBootClasspathUrlsWithoutExtractingOrChangingBytes(){
        assertThat(SoundService.mediaSource("jar:nested:/C:/Wada%20House/app.jar/!BOOT-INF/classes/!/sounds/attendance-success.wav"))
            .isEqualTo("jar:file:/C:/Wada%20House/app.jar!/BOOT-INF/classes/sounds/attendance-success.wav");
        assertThat(SoundService.mediaSource("file:/C:/classes/sounds/test.mp3")).isEqualTo("file:/C:/classes/sounds/test.mp3");
    }
    @Test void mapsEveryOutcomeToOriginalClasspathResource(){
        var expected=List.of("attendance-success.wav","attendance-duplicate.wav","attendance-error.mp3","attendance-pending.mp3",
            "fingerprint-unknown.mp3","fingerprint-unlinked.mp3","no-eligible-class.mp3","reader-disconnected.mp3",
            "reader-reconnected.wav","enrollment-success.mp3","enrollment-error.mp3",
            "enrollment-capture-success.mp3","enrollment-capture-error.mp3");
        assertThat(Arrays.stream(SoundEvent.values()).map(SoundService::resource).toList()).containsExactlyElementsOf(expected.stream().map(f->"/sounds/"+f).toList());
        for(var event:SoundEvent.values())assertThat(getClass().getResource(SoundService.resource(event))).isNotNull();
    }
    @Test void cachesClipsAppliesVolumeStopsPreviousAndHonorsDisable() throws Exception {
        var loads=new CopyOnWriteArrayList<String>();var actions=new LinkedBlockingQueue<String>();
        try(var service=new ClosingSoundService(new SoundService(SoundPreferences.DEFAULT,resource->{
            loads.add(resource);return new SoundService.Clip(){
                public void play(double volume){actions.add("play:"+volume);}
                public void stop(){actions.add("stop");}
            };
        }))){
            var sound=service.sound;
            sound.play(SoundEvent.ATTENDANCE_SUCCESS);assertThat(actions.poll(3,TimeUnit.SECONDS)).isEqualTo("play:0.5");
            sound.saved(new SoundPreferences.Saved(new SoundPreferences(true,23)));
            sound.play(SoundEvent.ATTENDANCE_SUCCESS);
            assertThat(actions.poll(3,TimeUnit.SECONDS)).isEqualTo("stop");assertThat(actions.poll(3,TimeUnit.SECONDS)).isEqualTo("play:0.23");
            assertThat(loads).hasSize(1);
            sound.saved(new SoundPreferences.Saved(new SoundPreferences(false,23)));
            assertThat(actions.poll(3,TimeUnit.SECONDS)).isEqualTo("stop");
            sound.play(SoundEvent.ATTENDANCE_ERROR);
            assertThat(actions.poll(150,TimeUnit.MILLISECONDS)).isNull();assertThat(loads).hasSize(1);
        }
    }
    @Test void missingFileAndPlaybackFailureAreIsolatedAndDoNotReload() throws Exception {
        var attempts=new LinkedBlockingQueue<String>();
        var loads=new CopyOnWriteArrayList<String>();
        var sound=new SoundService(SoundPreferences.DEFAULT,resource->{
            loads.add(resource);attempts.add(resource);
            if(resource.endsWith(".mp3"))throw new IllegalArgumentException("missing");
            return new SoundService.Clip(){public void stop(){}public void play(double v){throw new IllegalStateException("no audio device");}};
        });
        try{
            sound.play(SoundEvent.ATTENDANCE_ERROR);assertThat(attempts.poll(3,TimeUnit.SECONDS)).endsWith(".mp3");
            sound.play(SoundEvent.ATTENDANCE_ERROR);
            assertThat(attempts.poll(150,TimeUnit.MILLISECONDS)).isNull();
            sound.play(SoundEvent.ATTENDANCE_SUCCESS);assertThat(attempts.poll(3,TimeUnit.SECONDS)).endsWith(".wav");
            sound.play(SoundEvent.READER_RECONNECTED);assertThat(attempts.poll(3,TimeUnit.SECONDS)).endsWith("reader-reconnected.wav");
            assertThat(loads).hasSize(3);
        }finally{sound.close();}
    }
    private record ClosingSoundService(SoundService sound) implements AutoCloseable { public void close(){sound.close();} }
}
