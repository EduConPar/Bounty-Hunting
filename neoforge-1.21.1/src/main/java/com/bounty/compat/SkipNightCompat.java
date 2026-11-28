package com.bounty.compat;

import com.bounty.BountyMod;
import java.lang.reflect.Method;

/**
 * Fecha del calendario in-game de SkipNight, si está instalado.
 *
 * <p>Por reflexión a propósito: así este mod no necesita a SkipNight ni en compilación ni en runtime.
 * Devuelve null cuando no está, y entonces quien llama usa solo la fecha real.
 */
public final class SkipNightCompat {
   private static final Method CURRENT_DATE = resolve();

   private SkipNightCompat() {
   }

   private static Method resolve() {
      try {
         return Class.forName("dev.capi.skipnight.SkipNightApi").getMethod("currentDateString");
      } catch (ClassNotFoundException | NoSuchMethodException | LinkageError ignored) {
         return null;
      }
   }

   public static String currentDateOrNull() {
      if (CURRENT_DATE == null) {
         return null;
      }

      try {
         return (String)CURRENT_DATE.invoke(null);
      } catch (ReflectiveOperationException | RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo leer el calendario de SkipNight; se usará solo la fecha real", e);
         return null;
      }
   }
}
