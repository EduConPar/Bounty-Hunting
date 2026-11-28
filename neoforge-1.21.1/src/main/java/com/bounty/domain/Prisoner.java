package com.bounty.domain;

import java.util.UUID;

/**
 * Un buscado al que la versión antigua desterró al End. Ya no se destierra a nadie: esto solo se lee
 * del estado guardado para soltar a esos presos la próxima vez que entren.
 */
public class Prisoner {
   public String playerId;
   public String playerName;
   /** La orden por la que fue cazado, para saber a quién pertenece su perla. */
   public String bountyId;

   /** Destierro: siempre en el End, y nunca en el mismo sitio dos veces. */
   public int x;
   public int y;
   public int z;

   public long exiledAt;
   /**
    * true en cuanto ha pisado su isla de verdad.
    *
    * <p>Hasta entonces no se le vigila. Entre que le matan y reaparece sigue tirado donde murió, y sin
    * esto la comprobación de fugas le daba por escapado antes de haber llegado a la cárcel: la caza se
    * cerraba y la perla se deshacía en el mismo segundo en que se abría.
    */
   public boolean delivered;
   /** true en cuanto pisa cualquier otra dimensión: entonces la perla deja de servir. */
   public boolean escaped;
   /** Para avisar al dueño de la orden la próxima vez que entre. */
   public boolean escapeNotified;

   public UUID player() {
      try {
         return UUID.fromString(this.playerId);
      } catch (IllegalArgumentException | NullPointerException ignored) {
         return null;
      }
   }
}
