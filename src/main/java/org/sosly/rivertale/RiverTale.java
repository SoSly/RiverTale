package org.sosly.rivertale;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.sosly.rivertale.config.CommonConfig;

public final class RiverTale {
    public static final String MOD_ID = "rivertale";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static Path configFile;
    private static boolean development;
    private static boolean reTerraForged;

    private RiverTale() {}

    static void initialize(Path configDirectory, boolean dev, boolean rtf) {
        development = dev;
        reTerraForged = rtf;
        configFile = configDirectory.resolve(CommonConfig.Spec.FILE_NAME);
        try {
            CommonConfig.Spec.open(configFile);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load " + configFile, e);
        }
    }

    public static Path configFile() {
        return configFile;
    }

    public static boolean isDevelopment() {
        return development;
    }

    public static boolean hasReTerraForged() {
        return reTerraForged;
    }
}
