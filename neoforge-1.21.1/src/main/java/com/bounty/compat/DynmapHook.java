package com.bounty.compat;

import java.util.function.BiConsumer;
import org.dynmap.DynmapCommonAPI;
import org.dynmap.DynmapCommonAPIListener;

/**
 * Todo lo que toca dynmap, y nada más.
 *
 * <p>Vive aparte de {@link DynmapCompat} por una razón concreta: la máquina virtual necesita cargar
 * {@link DynmapCommonAPIListener} para poder verificar el método que registra el oyente, y lo hace
 * antes de ejecutar la comprobación de «¿está dynmap instalado?». Teniéndolo en la misma clase, un
 * servidor sin dynmap se caía al arrancar. Aquí solo se carga cuando ya se sabe que dynmap está.
 */
public final class DynmapHook {
   private static volatile DynmapCommonAPI api;

   private DynmapHook() {
   }

   /** Lo llama {@link DynmapCompat} por reflexión. Devuelve por dónde pedirle visibilidad. */
   public static BiConsumer<String, Boolean> install() {
      DynmapCommonAPIListener.register(new Hook());
      return DynmapHook::setVisible;
   }

   private static void setVisible(String player, Boolean visible) {
      DynmapCommonAPI current = api;
      if (current != null) {
         current.assertPlayerVisibility(player, visible, "bounty");
      }
   }

   private static final class Hook extends DynmapCommonAPIListener {
      @Override
      public void apiEnabled(DynmapCommonAPI enabled) {
         api = enabled;
      }

      @Override
      public void apiDisabled(DynmapCommonAPI disabled) {
         api = null;
      }
   }
}
