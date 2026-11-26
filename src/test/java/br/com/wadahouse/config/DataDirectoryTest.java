package br.com.wadahouse.config;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class DataDirectoryTest {
    @Test
    void selectsPersistentPlatformDirectoriesAndHonorsOverride() {
        Path home = Path.of(System.getProperty("user.home"));
        Path local = home.resolve("local-test");
        Path xdg = home.resolve("xdg-test");
        assertThat(DataDirectory.resolve("", "Windows 11", home.toString(), local.toString(), null))
                .isEqualTo(local.resolve("WadaHouse"));
        assertThat(DataDirectory.resolve("", "Windows 11", home.toString(), null, null))
                .isEqualTo(home.resolve("AppData/Local/WadaHouse"));
        assertThat(DataDirectory.resolve("", "Mac OS X", home.toString(), null, null))
                .isEqualTo(home.resolve("Library/Application Support/WadaHouse"));
        assertThat(DataDirectory.resolve("", "Linux", home.toString(), null, xdg.toString()))
                .isEqualTo(xdg.resolve("wadahouse"));
        assertThat(DataDirectory.resolve("", "Linux", home.toString(), null, "relative"))
                .isEqualTo(home.resolve(".local/share/wadahouse"));
        assertThat(DataDirectory.resolve(local.toString(), "Linux", home.toString(), null, null))
                .isEqualTo(local);
    }
}
