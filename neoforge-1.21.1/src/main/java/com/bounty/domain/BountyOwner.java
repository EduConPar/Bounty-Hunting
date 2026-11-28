package com.bounty.domain;

import java.util.UUID;

/**
 * Quién es dueño de una recompensa: un jugador suelto, una nación o una facción.
 *
 * <p>De ello depende quién puede añadir a la oferta y quién recoge la perla. Se guarda el tipo junto
 * al identificador porque un id de nación y uno de facción pueden coincidir.
 */
public class BountyOwner {
   public String type = Type.PLAYER.name();
   /** UUID del jugador cuando el tipo es PLAYER; id de la zona o facción en los otros casos. */
   public String id;
   /** Nombre para mostrar en los anuncios, congelado al crear la orden. */
   public String displayName;

   public BountyOwner() {
   }

   public static BountyOwner ofPlayer(UUID player, String name) {
      BountyOwner owner = new BountyOwner();
      owner.type = Type.PLAYER.name();
      owner.id = player.toString();
      owner.displayName = name;
      return owner;
   }

   public static BountyOwner ofNation(String zoneId, String displayName) {
      BountyOwner owner = new BountyOwner();
      owner.type = Type.NATION.name();
      owner.id = zoneId;
      owner.displayName = displayName;
      return owner;
   }

   public static BountyOwner ofFaction(String factionId, String displayName) {
      BountyOwner owner = new BountyOwner();
      owner.type = Type.FACTION.name();
      owner.id = factionId;
      owner.displayName = displayName;
      return owner;
   }

   public Type type() {
      try {
         return Type.valueOf(this.type);
      } catch (IllegalArgumentException ignored) {
         return Type.PLAYER;
      }
   }

   public UUID playerId() {
      try {
         return this.type() == Type.PLAYER ? UUID.fromString(this.id) : null;
      } catch (IllegalArgumentException ignored) {
         return null;
      }
   }

   public enum Type {
      PLAYER,
      NATION,
      FACTION
   }
}
