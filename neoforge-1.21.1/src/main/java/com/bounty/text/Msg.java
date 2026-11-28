package com.bounty.text;

import com.bounty.BountyMod;
import com.bounty.domain.SightingReason;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

/**
 * Los textos del mod, resueltos en el servidor.
 *
 * <p>No se usa {@link Component#translatable} a propósito: el mod es solo de servidor y los clientes son
 * vanilla, así que nadie tendría el fichero de idioma y se leerían las claves en crudo. Aquí se
 * traduce antes de enviar y por el cable solo viaja texto ya hecho.
 */
public final class Msg {
   private static volatile Map<String, String> table = Map.of();

   private Msg() {
   }

   public static void init(String language) {
      Map<String, String> merged = new HashMap<>(load("en_us"));
      if (!language.equals("en_us")) {
         merged.putAll(load(language));
      }

      table = merged;
   }

   private static Map<String, String> load(String language) {
      String path = "/assets/bounty/lang/" + language + ".json";

      try (InputStream in = Msg.class.getResourceAsStream(path)) {
         if (in == null) {
            BountyMod.LOGGER.warn("No existe el fichero de idioma {}; se ignora", path);
            return Map.of();
         }

         JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         Map<String, String> map = new HashMap<>();

         for (Entry<String, JsonElement> entry : json.entrySet()) {
            map.put(entry.getKey(), entry.getValue().getAsString());
         }

         return map;
      } catch (IOException | RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo leer el fichero de idioma {}", path, e);
         return Map.of();
      }
   }

   /** El texto ya formateado. Devuelve la propia clave si falta, para que el fallo se vea y no calle. */
   public static String raw(String key, Object... args) {
      String pattern = table.get(key);
      if (pattern == null) {
         return key;
      }

      if (args.length == 0) {
         return pattern;
      }

      try {
         return String.format(pattern, args);
      } catch (IllegalFormatException e) {
         return pattern;
      }
   }

   public static MutableComponent t(String key, Object... args) {
      return Component.literal(raw(key, args));
   }

   public static MutableComponent gold(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.GOLD);
   }

   public static MutableComponent red(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.RED);
   }

   public static MutableComponent green(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.GREEN);
   }

   public static MutableComponent gray(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.GRAY);
   }

   public static MutableComponent yellow(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.YELLOW);
   }

   /** El motivo de un avistamiento, en palabras. */
   public static String reason(SightingReason reason) {
      return reason(reason, null);
   }

   /**
    * El motivo, nombrando al culpable si se sabe quién fue.
    *
    * <p>La variante con nombre se busca añadiendo {@code _detail} a la clave. Así cualquier motivo
    * puede ganar una versión con nombre —quién le vio, a quién mató, qué invocó— sin tocar esto.
    */
   public static String reason(SightingReason reason, String detail) {
      if (reason == null) {
         return raw("bounty.sighting.unknown");
      }

      if (detail != null) {
         String named = reason.translationKey() + "_detail";
         if (table.containsKey(named)) {
            return raw(named, detail);
         }
      }

      return raw(reason.translationKey());
   }

   /** El nombre del mundo tal y como se lee, no su identificador de registro. */
   public static String dimension(String dimensionId) {
      String id = dimensionId == null ? "" : dimensionId;
      int colon = id.indexOf(58);
      String path = colon >= 0 ? id.substring(colon + 1) : id;

      return switch (path) {
         case "overworld", "the_nether", "the_end" -> raw("bounty.dimension." + path);
         default -> path;
      };
   }
}
