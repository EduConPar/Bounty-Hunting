package com.bounty.state;

import com.bounty.domain.Bounty;
import com.bounty.domain.BountyOwner;
import com.bounty.domain.Contribution;
import com.bounty.domain.Prisoner;
import com.bounty.domain.Sighting;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Todo el estado del mod en memoria. Quien lo cambie avisa a los oyentes para que se guarde en disco.
 *
 * <p>Las órdenes se indexan por su propio id y no por el buscado, porque un mismo jugador puede tener
 * varias encima puestas por gente distinta.
 */
public class BountyState {
   private final Map<String, Bounty> bounties = new LinkedHashMap<>();
   /**
    * Presos de la versión con destierro al End que aún no han vuelto a entrar. Solo se guardan para
    * poder soltarlos (quitarles la reaparición en la isla) la próxima vez que se conecten.
    */
   private final Map<String, Prisoner> prisoners = new LinkedHashMap<>();
   /** Devoluciones pendientes de entregar, por jugador que no estaba conectado al cancelarse. */
   private final Map<String, List<Contribution>> pendingRefunds = new LinkedHashMap<>();
   private final List<Runnable> listeners = new ArrayList<>();

   public void addListener(Runnable listener) {
      this.listeners.add(listener);
   }

   /** Fuerza un guardado. Lo usa el reinicio de pruebas, que vacía sin pasar por los métodos normales. */
   public void touch() {
      this.changed();
   }

   private void changed() {
      for (Runnable listener : this.listeners) {
         listener.run();
      }
   }

   public Map<String, List<Contribution>> pendingRefunds() {
      return this.pendingRefunds;
   }

   public Collection<Bounty> bounties() {
      return this.bounties.values();
   }

   public Optional<Bounty> bounty(String id) {
      return Optional.ofNullable(this.bounties.get(id));
   }

   /** Órdenes en curso sobre un jugador. Puede haber varias de dueños distintos. */
   public List<Bounty> activeOn(UUID target) {
      String id = target.toString();
      return this.bounties.values().stream().filter(b -> b.isActive() && id.equals(b.targetId)).toList();
   }

   public List<Bounty> active() {
      return this.bounties.values().stream().filter(Bounty::isActive).toList();
   }

   public boolean isWanted(UUID player) {
      return !this.activeOn(player).isEmpty();
   }

   public Bounty open(UUID target, String targetName, BountyOwner owner, List<Contribution> rewards, long now, String serverDate) {
      Bounty bounty = new Bounty();
      bounty.id = uniqueId(targetName);
      bounty.targetId = target.toString();
      bounty.targetName = targetName;
      bounty.owner = owner;
      bounty.createdAt = now;
      bounty.createdServerDate = serverDate;
      bounty.contributions.addAll(rewards);
      this.bounties.put(bounty.id, bounty);
      this.changed();
      return bounty;
   }

   /** Las ofertas solo crecen: en ningún momento se permite sacar objetos de una orden abierta. */
   public void addRewards(Bounty bounty, List<Contribution> rewards) {
      bounty.contributions.addAll(rewards);
      this.changed();
   }

   public void addSighting(Bounty bounty, Sighting sighting) {
      bounty.sightings.add(sighting);
      this.changed();
   }

   /** {@code hunter} solo es null en órdenes antiguas, de cuando desconectarse te encerraba sin cazador. */
   public void markClaimed(Bounty bounty, UUID hunter, String hunterName, long now) {
      bounty.status = Bounty.Status.CLAIMED.name();
      bounty.hunterId = hunter == null ? null : hunter.toString();
      bounty.hunterName = hunterName;
      bounty.claimedAt = now;
      this.changed();
   }

   public void markRewardCollected(Bounty bounty) {
      bounty.rewardCollected = true;
      bounty.contributions.clear();
      this.closeIfDone(bounty);
      this.changed();
   }

   private void closeIfDone(Bounty bounty) {
      if (bounty.status() == Bounty.Status.CLAIMED && bounty.rewardCollected) {
         bounty.status = Bounty.Status.CLOSED.name();
      }
   }

   /**
    * Cierra la orden y devuelve lo ofrecido a quien lo puso.
    *
    * <p>Lo de quien esté conectado se le da en mano; lo de quien no, queda apuntado y se le entrega
    * la próxima vez que entre. Nada se evapora por no estar en el momento de cancelar.
    */
   public List<Contribution> cancel(Bounty bounty) {
      List<Contribution> refunds = new ArrayList<>(bounty.contributions);
      bounty.contributions.clear();
      bounty.status = Bounty.Status.CLOSED.name();
      this.changed();
      return refunds;
   }

   public void queueRefund(UUID player, Contribution contribution) {
      this.pendingRefunds.computeIfAbsent(player.toString(), key -> new ArrayList<>()).add(contribution);
      this.changed();
   }

   /** Saca y olvida lo que se le debía a un jugador. */
   public List<Contribution> takeRefunds(UUID player) {
      List<Contribution> owed = this.pendingRefunds.remove(player.toString());
      if (owed == null || owed.isEmpty()) {
         return List.of();
      }

      this.changed();
      return owed;
   }

   /** Presos antiguos pendientes de soltar, para guardarlos. */
   public Collection<Prisoner> legacyPrisoners() {
      return this.prisoners.values();
   }

   /** Saca al jugador de la lista de presos antiguos. Vacío si no estaba. */
   public Optional<Prisoner> releaseLegacyPrisoner(UUID player) {
      Prisoner prisoner = this.prisoners.remove(player.toString());
      if (prisoner != null) {
         this.changed();
      }

      return Optional.ofNullable(prisoner);
   }

   public void loadFrom(Collection<Bounty> loadedBounties, Collection<Prisoner> loadedPrisoners, Map<String, List<Contribution>> loadedRefunds) {
      this.bounties.clear();
      this.prisoners.clear();
      this.pendingRefunds.clear();
      if (loadedRefunds != null) {
         this.pendingRefunds.putAll(loadedRefunds);
      }


      for (Bounty bounty : loadedBounties) {
         bounty.normalize();
         // Las cobradas cuyo botín ya se recogió solo esperaban la perla, que ya no existe.
         this.closeIfDone(bounty);
         this.bounties.put(bounty.id, bounty);
      }

      for (Prisoner prisoner : loadedPrisoners) {
         this.prisoners.put(prisoner.playerId, prisoner);
      }
   }

   private String uniqueId(String targetName) {
      String base = targetName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("(^_+|_+$)", "");
      if (base.isEmpty()) {
         base = "bounty";
      }

      if (!this.bounties.containsKey(base)) {
         return base;
      }

      int suffix = 2;
      while (this.bounties.containsKey(base + "_" + suffix)) {
         suffix++;
      }

      return base + "_" + suffix;
   }
}
