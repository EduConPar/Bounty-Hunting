package com.bounty.config;

import com.bounty.BountyMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Lo único configurable: el idioma en el que el servidor manda los mensajes. */
public record BountyConfig(String language) {
   public static final String DEFAULT_LANGUAGE = "en_us";
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

   public static BountyConfig load(Path configDir) {
      Path file = configDir.resolve("bounty.json");

      try {
         if (Files.exists(file)) {
            BountyConfig config = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), BountyConfig.class);
            if (config != null && config.language != null) {
               return config;
            }
         }

         BountyConfig defaults = new BountyConfig(DEFAULT_LANGUAGE);
         Files.createDirectories(configDir);
         Files.writeString(file, GSON.toJson(defaults), StandardCharsets.UTF_8);
         return defaults;
      } catch (IOException | RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo leer la configuración; se usa {}", DEFAULT_LANGUAGE, e);
         return new BountyConfig(DEFAULT_LANGUAGE);
      }
   }
}
