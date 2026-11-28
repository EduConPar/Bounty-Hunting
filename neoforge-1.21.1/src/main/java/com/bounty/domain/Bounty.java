package com.bounty.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Una orden de captura sobre un jugador.
 *
 * <p>Las recompensas se guardan como NBT de {@link net.minecraft.world.item.ItemStack} serializado, no como
 * referencias al inventario de nadie: los objetos se retiran al crear la orden y viven aquí hasta que
 * alguien los reclame, así que deben sobrevivir a reinicios aunque el que la puso no vuelva nunca.
 */
public class Bounty {
   public String id;
   public String targetId;
   public String targetName;
   public BountyOwner owner = new BountyOwner();
   public long createdAt;
   public String createdServerDate;

   /**
    * Lo ofrecido, con el nombre de quien puso cada cosa. Solo se añade: de una orden abierta no se
    * saca nada salvo cancelándola entera, y entonces vuelve a sus dueños.
    */
   public List<Contribution> contributions = new ArrayList<>();

   public String status = Status.ACTIVE.name();
   /** Quién cobró al buscado. Null mientras siga libre. */
   public String hunterId;
   public String hunterName;
   public long claimedAt;

   /** true cuando el cazador ya se ha llevado el botín. */
   public boolean rewardCollected;

   public List<Sighting> sightings = new ArrayList<>();

   public void normalize() {
      if (this.contributions == null) {
         this.contributions = new ArrayList<>();
      }

      if (this.sightings == null) {
         this.sightings = new ArrayList<>();
      }

      if (this.owner == null) {
         this.owner = new BountyOwner();
      }
   }

   public UUID target() {
      try {
         return UUID.fromString(this.targetId);
      } catch (IllegalArgumentException | NullPointerException ignored) {
         return null;
      }
   }

   public Status status() {
      try {
         return Status.valueOf(this.status);
      } catch (IllegalArgumentException ignored) {
         return Status.ACTIVE;
      }
   }

   public boolean isActive() {
      return this.status() == Status.ACTIVE;
   }

   /** Cuántas pilas hay ofrecidas. */
   public int rewardCount() {
      return this.contributions.size();
   }

   /** El último avistamiento, que es al que apunta la brújula. */
   public Sighting lastSighting() {
      return this.sightings.isEmpty() ? null : this.sightings.get(this.sightings.size() - 1);
   }

   public enum Status {
      /** En curso: el buscado sigue libre. */
      ACTIVE,
      /** Cazado; queda por que el cazador recoja el botín. */
      CLAIMED,
      /** Cerrada: ya no queda nada por recoger. */
      CLOSED
   }
}
