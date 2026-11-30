package br.com.wadahouse;

import br.com.wadahouse.view.StudentTerminalWindow;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

@EnabledIfSystemProperty(named="wadahouse.terminalUiTest",matches="true")
class StudentTerminalUiTest {
    @TempDir Path directory;
    Stage stage;
    <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS);}
    void await(BooleanSupplier test)throws Exception{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!fx(test::getAsBoolean)&&System.nanoTime()<until)Thread.sleep(50);assertThat(fx(test::getAsBoolean)).isTrue();}
    Label label(String id){return (Label)stage.getScene().lookup("#"+id);}
    @Test void nonmodalTerminalPersistsBeforeSuccessQueuesResponsesAndClosingDoesNotStopReader()throws Exception{
        var ready=new CompletableFuture<Void>();Platform.startup(()->{Platform.setImplicitExit(false);ready.complete(null);});ready.get(20,TimeUnit.SECONDS);
        var f=new BiometricAttendanceMonitorTest();f.directory=directory;f.setup();var lesson=f.running();f.start(null);
        try{
            var window=f.context.getBean(StudentTerminalWindow.class);
            fx(()->{window.show();stage=(Stage)Window.getWindows().stream().filter(w->w instanceof Stage s&&s.getTitle().contains("Terminal do aluno")).findFirst().orElseThrow();assertThat(stage.getModality()).isEqualTo(Modality.NONE);assertThat(stage.isResizable()).isTrue();return null;});
            for(int[] size:new int[][]{{1366,768},{1680,900},{1920,1080}}){
                fx(()->{stage.setMaximized(false);stage.setWidth(size[0]);stage.setHeight(size[1]);return null;});Thread.sleep(150);
                fx(()->{
                    var root=stage.getScene().getRoot();root.applyCss();root.layout();
                    for(var n:root.lookupAll(".label")){var b=n.localToScene(n.getBoundsInLocal());assertThat(b.getMinX()).isGreaterThanOrEqualTo(0);assertThat(b.getMaxX()).isLessThanOrEqualTo(stage.getScene().getWidth()+1);}
                    var image=root.snapshot(null,null);var bitmap=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    for(int y=0;y<bitmap.getHeight();y++)for(int x=0;x<bitmap.getWidth();x++)bitmap.setRGB(x,y,image.getPixelReader().getArgb(x,y));
                    var path=Path.of("target","phase44","terminal-"+size[0]+"x"+size[1]+".png");Files.createDirectories(path.getParent());javax.imageio.ImageIO.write(bitmap,"png",path.toFile());return null;
                });
            }
            // Reabrir pela mesma janela não cria outra instância nem interrompe o leitor.
            fx(()->{window.show();return null;});
            fx(()->{assertThat(Window.getWindows().stream().filter(w->w instanceof Stage s&&s.getTitle().contains("Terminal do aluno")).count()).isEqualTo(1);assertThat(stage.isShowing()).isTrue();return null;});
            fx(()->{stage.setIconified(true);return null;});assertThat(f.monitor.running()).isTrue();
            fx(()->{window.show();return null;});
            await(()->!stage.isIconified());
            fx(()->{assertThat(stage.isShowing()).isTrue();assertThat(Window.getWindows().stream().filter(w->w instanceof Stage s&&s.getTitle().contains("Terminal do aluno")).count()).isEqualTo(1);return null;});
            f.scan(900001);
            await(()->label("terminal-message").getText().contains("registrada com sucesso"));assertThat(f.repo.attendance(lesson.id())).hasSize(1);
            fx(()->{stage.getScene().getRoot().applyCss();assertThat(label("terminal-title").getTextFill()).isEqualTo(javafx.scene.paint.Color.web("#166534"));return null;});
            f.waitFor(()->f.captures.get()==2);f.scan(900001);
            await(()->label("terminal-message").getText().contains("já registrada"));
            await(()->label("terminal-title").getText().equals("Apresente sua digital"));
            f.monitor.stop().join();f.sessions.close(lesson.id(),f.current(lesson.id()).revision(),false,"Conferência concluída no teste");
            f.monitor.allowAutomatic();int before=f.captures.get();f.context.getBean(br.com.wadahouse.service.AutomaticBiometricCoordinator.class).tick();
            f.waitFor(()->f.captures.get()>before);f.scan(900001);
            await(()->label("terminal-message").getText().contains("Nenhuma aula"));
            fx(()->{assertThat(label("terminal-title").getText()).isEqualTo(f.pupil.fullName());stage.getScene().getRoot().applyCss();assertThat(label("terminal-title").getTextFill()).isEqualTo(javafx.scene.paint.Color.web("#92400E"));return null;});
            fx(()->{stage.fireEvent(new WindowEvent(stage,WindowEvent.WINDOW_CLOSE_REQUEST));stage.hide();return null;});
            assertThat(f.monitor.running()).isTrue();assertThat(f.repo.attendance(lesson.id())).hasSize(1);
        }finally{fx(()->{for(var w:List.copyOf(Window.getWindows()))w.hide();return null;});f.shutdown();Platform.exit();}
    }
}
