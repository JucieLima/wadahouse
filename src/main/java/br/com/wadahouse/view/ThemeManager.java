package br.com.wadahouse.view;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.AuthorizationService;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.*;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.springframework.stereotype.Component;

/** One presentation coordinator for existing scenes, future dialogs, context menus and the terminal. */
@Component
public final class ThemeManager {
    private static ThemeManager active;
    private static final String BASE=url("/css/base.css");
    private static final String CONTROLS=url("/css/controls.css");
    private final AppearancePreferences preferences;
    private final AuthorizationService authorization;
    private VisualTheme theme;
    private String warning="";
    private volatile boolean observing;
    private volatile br.com.wadahouse.model.AcademyLogo storedLogo;
    private long imageRevision=-1;
    private Image academyImage,academyWindowIcon;
    private String logoWarning="";
    private final Map<VisualTheme,Image> fallbackIcons=new EnumMap<>(VisualTheme.class);
    private final Set<Scene> scenes=Collections.newSetFromMap(new WeakHashMap<>());
    private final Map<Window,ChangeListener<Scene>> windows=new WeakHashMap<>();
    private final List<WeakReference<BrandMark>> marks=new ArrayList<>();
    private final ListChangeListener<Window> windowChanges=change->{while(change.next()){
        if(change.wasAdded())change.getAddedSubList().forEach(this::watchWindow);
        if(change.wasRemoved())for(var window:change.getRemoved()){var listener=windows.remove(window);if(listener!=null)window.sceneProperty().removeListener(listener);}
    }};
    @org.springframework.beans.factory.annotation.Autowired
    public ThemeManager(Path dataDirectory,AuthorizationService authorization,br.com.wadahouse.service.AcademySettingsService academy){
        this.authorization=authorization;preferences=new AppearancePreferences(dataDirectory);
        try{theme=preferences.read();}catch(IOException failure){theme=VisualTheme.KIMURA_WADA;warning="Não foi possível ler a identidade visual salva. O tema padrão está em uso; selecione novamente para salvar.";}
        storedLogo=academy.applicationLogo();
        active=this;BrandMark.registration=this::register;
    }
    /** Recovery/contingency presentation without Spring, database access or configuration writes. */
    public static void initializeStandalone(Path configDirectory){if(active==null)new ThemeManager(configDirectory);}
    private ThemeManager(Path configDirectory){
        authorization=null;preferences=new AppearancePreferences(configDirectory);
        try{theme=preferences.read();}catch(IOException failure){theme=VisualTheme.KIMURA_WADA;}
        storedLogo=new br.com.wadahouse.model.AcademyLogo(null,0);active=this;BrandMark.registration=this::register;
    }
    public static ThemeManager current(){if(active==null)throw new IllegalStateException("Gerenciamento de temas não inicializado.");return active;}
    public VisualTheme theme(){return theme;}
    public String warning(){return warning.isBlank()?logoWarning:warning;}
    /** Called on a background task. The UI changes only after successful persistence. */
    public void persist(VisualTheme value) throws IOException {if(authorization==null)throw new SecurityException("A recuperação não altera a identidade visual.");authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);preferences.save(value);}
    public void apply(VisualTheme value){
        if(!Platform.isFxApplicationThread())throw new IllegalStateException("Aplique o tema pela interface gráfica.");
        theme=Objects.requireNonNull(value);warning="";
        for(var scene:List.copyOf(scenes))applyRoot(scene.getRoot());
        marks.removeIf(reference->reference.get()==null);for(var reference:marks){var mark=reference.get();if(mark!=null)mark.render(theme,applicationImage());}
        Window.getWindows().forEach(this::watchWindow);
    }
    public static void install(Parent root){
        root.sceneProperty().addListener((o,a,b)->{if(b!=null&&active!=null)active.watch(b);});
        if(root.getScene()!=null&&active!=null)active.watch(root.getScene());
    }
    public void watch(Scene scene){
        if(scene==null)return;
        if(!observing){observing=true;Window.getWindows().addListener(windowChanges);List.copyOf(Window.getWindows()).forEach(this::watchWindow);}
        if(scenes.add(scene))scene.rootProperty().addListener((o,a,b)->applyRoot(b));
        applyRoot(scene.getRoot());
    }
    private void watchWindow(Window window){
        if(!windows.containsKey(window)){ChangeListener<Scene> listener=(o,a,b)->watch(b);windows.put(window,listener);window.sceneProperty().addListener(listener);}
        watch(window.getScene());
        if(window instanceof Stage stage)stage.getIcons().setAll(windowIcon());
    }
    @org.springframework.context.event.EventListener
    public void logoSaved(br.com.wadahouse.model.AcademyLogo saved){
        synchronized(this){if(saved.revision()<storedLogo.revision())return;storedLogo=saved;}
        if(observing)Platform.runLater(this::refreshBranding);
    }
    private void refreshBranding(){
        Image image=applicationImage();marks.removeIf(reference->reference.get()==null);
        for(var reference:marks){var mark=reference.get();if(mark!=null)mark.render(theme,image);}
        for(var window:List.copyOf(Window.getWindows()))if(window instanceof Stage stage)stage.getIcons().setAll(windowIcon());
    }
    private Image applicationImage(){
        var saved=storedLogo;
        if(imageRevision!=saved.revision()){
            imageRevision=saved.revision();academyWindowIcon=null;byte[] data=saved.image();academyImage=data==null?null:new Image(new java.io.ByteArrayInputStream(data));logoWarning="";
            if(academyImage!=null&&academyImage.isError()){
                academyImage=null;logoWarning="Não foi possível exibir o logotipo salvo. Selecione uma imagem válida nas configurações.";
                org.slf4j.LoggerFactory.getLogger(getClass()).warn(logoWarning);
            }
        }
        return academyImage;
    }
    private Image windowIcon(){
        var image=applicationImage();if(image==null)return fallbackIcons.computeIfAbsent(theme,this::defaultWindowIcon);
        if(academyWindowIcon==null){
            var fitted=new javafx.scene.image.ImageView(image);fitted.setPreserveRatio(true);fitted.setFitWidth(64);fitted.setFitHeight(64);
            academyWindowIcon=snapshotIcon(new javafx.scene.layout.StackPane(fitted));
        }
        return academyWindowIcon;
    }
    private Image snapshotIcon(Parent canvas){
        canvas.getStyleClass().add("window-brand-canvas");if(!canvas.getStylesheets().contains(BASE))canvas.getStylesheets().add(BASE);
        new Scene(canvas,64,64);canvas.applyCss();canvas.layout();var parameters=new javafx.scene.SnapshotParameters();parameters.setFill(javafx.scene.paint.Color.TRANSPARENT);parameters.setViewport(new javafx.geometry.Rectangle2D(0,0,64,64));
        var snapshot=canvas.snapshot(parameters,null);
        // Snapshots use INT_ARGB_PRE, which Quantum's native icon selector ignores.
        // Decode a tiny in-memory PNG to obtain the supported BYTE_BGRA_PRE format.
        var pixels=new int[64*64];snapshot.getPixelReader().getPixels(0,0,64,64,javafx.scene.image.PixelFormat.getIntArgbInstance(),pixels,0,64);
        var bitmap=new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_ARGB);bitmap.setRGB(0,0,64,64,pixels,0,64);
        try(var png=new java.io.ByteArrayOutputStream()){
            javax.imageio.ImageIO.write(bitmap,"png",png);
            return new Image(new java.io.ByteArrayInputStream(png.toByteArray()));
        }catch(IOException failure){throw new IllegalStateException("Não foi possível preparar o ícone da janela.",failure);}
    }
    private Image defaultWindowIcon(VisualTheme identity){
        // Render the same FXML glyph used by the menu, with the current identity's colors.
        var mark=new BrandMark();mark.setOriginalExtent(64);mark.setIconSize(48);mark.render(identity,null);
        var canvas=new javafx.scene.layout.StackPane(mark);canvas.getStyleClass().add(identity==VisualTheme.ORIGINAL?"theme-original":"theme-kimura");
        canvas.getStylesheets().setAll(BASE,url(identity.stylesheet()));
        return snapshotIcon(canvas);
    }

    private void applyRoot(Parent root){
        var sheets=root.getStylesheets();
        if(!sheets.contains(BASE))sheets.add(BASE);
        sheets.remove(url(VisualTheme.ORIGINAL.stylesheet()));sheets.remove(url(VisualTheme.KIMURA_WADA.stylesheet()));
        sheets.add(url(theme.stylesheet()));
        sheets.remove(CONTROLS);sheets.add(CONTROLS);
        root.getStyleClass().removeAll("theme-kimura","theme-original");root.getStyleClass().add(theme==VisualTheme.KIMURA_WADA?"theme-kimura":"theme-original");
        root.applyCss();
        ContentSizing.install(root);
    }
    void register(BrandMark mark){marks.add(new WeakReference<>(mark));mark.render(theme,applicationImage());}
    private static String url(String resource){return Objects.requireNonNull(ThemeManager.class.getResource(resource),resource).toExternalForm();}
    @PreDestroy void dispose(){
        if(active==this){active=null;BrandMark.registration=null;}
        if(!observing)return;
        Runnable detach=()->{Window.getWindows().removeListener(windowChanges);windows.forEach((window,listener)->window.sceneProperty().removeListener(listener));windows.clear();scenes.clear();marks.clear();};
        if(Platform.isFxApplicationThread())detach.run();else try{Platform.runLater(detach);}catch(IllegalStateException stopped){/* no toolkit remains */}
    }
}
