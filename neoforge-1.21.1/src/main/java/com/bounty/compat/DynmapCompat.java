package com.bounty.compat;

import com.bounty.BountyMod;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import net.neoforged.fml.ModList;

/**
 * Delata en el mapa a quien está en busca y captura.
 *
 * <p>Mientras dura la marca no se puede uno esconder del mapa: es media gracia de estar buscado. Se
 * impone la visibilidad por encima de que el jugador se haya ocultado él mismo, y se retira en cuanto
 * la marca caduca — sin dejarle marcado para siempre, que sería un castigo que nadie ha pedido.
 *
 * <p>Aquí no se nombra ni una clase de dynmap: todas viven en {@link DynmapHook}, que solo se carga
 * si dynmap está instalado. Mezclarlas impedía arrancar a los servidores que no lo tienen.
 */
public final class DynmapCompat {
   private static final boolean LOADED = ModList.get().isLoaded("dynmap");
   private static volatile BiConsumer<String, Boolean> visibility;
   /** A quién se está forzando ahora mismo, para no repetir la orden ni olvidarse de soltarlo. */
   private static final Set<String> forced = new HashSet<>();

   private DynmapCompat() {
   }

   public static boolean available() {
      return visibility != null;
   }

   /** Se engancha a dynmap si está. Hay que llamarlo una vez al arrancar el mod. */
   @SuppressWarnings("unchecked")
   public static void init() {
      if (!LOADED) {
         return;
      }

      try {
         visibility = (BiConsumer<String, Boolean>)Class.forName("com.bounty.compat.DynmapHook").getMethod("install").invoke(null);
         BountyMod.LOGGER.info("dynmap detectado: los buscados saldrán en el mapa");
      } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo enganchar con dynmap; los buscados no saldrán en el mapa", e);
      }
   }

   /** Fuerza o suelta la visibilidad de un jugador en el mapa. */
   public static void setHunted(String playerName, boolean hunted) {
      BiConsumer<String, Boolean> setter = visibility;
      if (setter == null || playerName == null) {
         return;
      }

      try {
         if (hunted) {
            if (forced.add(playerName)) {
               setter.accept(playerName, true);
            }
         } else if (forced.remove(playerName)) {
            setter.accept(playerName, false);
         }
      } catch (RuntimeException e) {
         BountyMod.LOGGER.error("No se pudo cambiar la visibilidad de {} en dynmap", playerName, e);
      }
   }
}
