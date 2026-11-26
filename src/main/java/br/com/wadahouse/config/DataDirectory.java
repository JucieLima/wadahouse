package br.com.wadahouse.config;

import java.nio.file.Path;
import java.util.Locale;

/** Resolve dados fora da pasta de instalação e do diretório de trabalho. */
public final class DataDirectory {
    private DataDirectory() {
    }

    public static Path resolve(String override) {
        return resolve(override, System.getProperty("os.name"), System.getProperty("user.home"),
                System.getenv("LOCALAPPDATA"), System.getenv("XDG_DATA_HOME"));
    }

    static Path resolve(String override, String os, String home, String localAppData, String xdgDataHome) {
        if (present(override)) {
            return Path.of(override).toAbsolutePath().normalize();
        }
        String platform = os.toLowerCase(Locale.ROOT);
        Path directory;
        if (platform.startsWith("windows")) {
            directory = present(localAppData) ? Path.of(localAppData) : Path.of(home, "AppData", "Local");
            directory = directory.resolve("WadaHouse");
        } else if (platform.contains("mac")) {
            directory = Path.of(home, "Library", "Application Support", "WadaHouse");
        } else {
            directory = present(xdgDataHome) && Path.of(xdgDataHome).isAbsolute()
                    ? Path.of(xdgDataHome) : Path.of(home, ".local", "share");
            directory = directory.resolve("wadahouse");
        }
        return directory.toAbsolutePath().normalize();
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
