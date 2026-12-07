package distribution;

import br.com.wadahouse.config.*;
import br.com.wadahouse.service.InitialSetupService;
import br.com.wadahouse.service.biometric.*;
import com.sun.jna.NativeLibrary;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletionException;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** External image fixture: enabled SDK with no device, exclusively through a known native test double. */
public final class EnabledBiometricSmoke {
    static ConfigurableApplicationContext start(Path root){
        return new SpringApplicationBuilder(SpringConfiguration.class).web(WebApplicationType.NONE).headless(false)
            .run("--spring.profiles.active=production","--wadahouse.data-dir="+root,"--logging.file.name="+root.resolve("test.log"),
                "--wadahouse.biometric.enabled=true","--wadahouse.biometric.serial-port=COM_TEST","--wadahouse.automation.enabled=false");
    }
    public static void main(String[] args)throws Exception {
        Path root=Path.of(args[0]).toAbsolutePath(),dll=Path.of(args[1]).toAbsolutePath();
        if(Files.exists(root))throw new IllegalArgumentException("Use a new isolated directory.");
        String binary=new String(Files.readAllBytes(dll),StandardCharsets.ISO_8859_1);
        if(!binary.contains("MOCK_READER")||!binary.contains("MOCK_SECRET_REFERENCE")||!"init_error".equals(System.getenv("IDBIO_MOCK_CASE")))
            throw new IllegalStateException("Only the native test double in init_error mode is permitted.");
        NativeLibrary.getInstance(dll.toString());NativeLibrary.addSearchPath("cidbio",dll.getParent().toString());
        if(!Files.isSameFile(NativeLibrary.getInstance("cidbio").getFile().toPath(),dll))throw new IllegalStateException("Unexpected native binding.");
        try(var context=start(root)){
            var reader=context.getBean(BiometricReader.class);
            try{reader.initialize().join();throw new AssertionError("Expected no-device failure.");}
            catch(CompletionException failure){
                if(!(failure.getCause() instanceof BiometricException bio)||!bio.sdkCode().equals("ERROR_NO_DEVICE"))throw failure;
            }
            if(context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM app_user",Integer.class)!=0)throw new AssertionError("Unexpected data.");
            if(context.getBean(InitialSetupService.class).state()!=InitialSetupService.State.NEW)throw new AssertionError("Administrative startup unavailable.");
            try(var second=start(root)){throw new AssertionError("Second independent context must be refused.");}
            catch(RuntimeException expected){if(!StartupFailure.message(expected).contains("instalação está em uso"))throw expected;}
        }
        try(var restarted=start(root)){
            if(restarted.getBean(InitialSetupService.class).state()!=InitialSetupService.State.NEW)throw new AssertionError("Restart failed.");
        }
        if(Files.exists(root.resolve("security/biometric.key")))throw new AssertionError("No key creation in this check.");
        System.out.println("ENABLED_EXTERNAL_SDK_NO_DEVICE_OK; administrative startup; second context refused; clean restart; native test double only.");
    }
}
