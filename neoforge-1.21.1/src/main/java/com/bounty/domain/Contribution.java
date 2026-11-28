package com.bounty.domain;

import java.util.UUID;

/**
 * Una pila de recompensa junto con quién la puso.
 *
 * <p>Guardar el nombre de quien aporta no es adorno: una orden a nombre de una nación la engorda
 * mucha gente, y si se cancela hay que devolverle a cada uno exactamente lo que metió, no un reparto
 * a ojo. Sin esta atribución, cancelar sería robar a unos para pagar a otros.
 */
public class Contribution {
   /** UUID de quien lo puso. Null solo en datos viejos o de prueba. */
   public String playerId;
   public String playerName;
   /** La pila serializada, tal y como se depositó. */
   public String item;

   public Contribution() {
   }

   public Contribution(UUID player, String playerName, String item) {
      this.playerId = player == null ? null : player.toString();
      this.playerName = playerName;
      this.item = item;
   }

   public UUID player() {
      try {
         return this.playerId == null ? null : UUID.fromString(this.playerId);
      } catch (IllegalArgumentException ignored) {
         return null;
      }
   }
}
