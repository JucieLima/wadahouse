package br.com.wadahouse.bootstrap;

/** Plain-JDK launcher; no SDK code can execute until its fixed installation has been verified. */
public final class DistributionBootstrap {
    private DistributionBootstrap(){}
    public static void main(String[] args)throws Exception {
        System.setProperty("wadahouse.install.app",java.nio.file.Path.of(DistributionBootstrap.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent().toString());
        var sdk=SdkInstallation.inspect();
        System.setProperty("wadahouse.distribution","true");System.setProperty("wadahouse.sdk.status",sdk.message());
        System.setProperty("loader.path",sdk.available()?sdk.directory().toString():"");
        System.setProperty("jna.library.path",sdk.available()?sdk.directory().resolve("native").toString():"__WADAHOUSE_SDK_NOT_AVAILABLE__");
        Class.forName("org.springframework.boot.loader.launch.PropertiesLauncher").getMethod("main",String[].class).invoke(null,(Object)args);
    }
}
