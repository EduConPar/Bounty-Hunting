package com.bounty.hunt;

import com.bounty.BountyMod;
import com.bounty.compat.SkipNightCompat;
import com.bounty.compat.DynmapCompat;
import com.bounty.compat.WarModCompat;
import com.bounty.domain.Bounty;
import com.bounty.domain.Contribution;
import com.bounty.domain.Sighting;
import com.bounty.domain.SightingReason;
import com.bounty.state.BountyState;
import com.bounty.state.RewardItems;
import com.bounty.text.Msg;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/**
 * El pulso del mod: quién delata a quién y la caza.
 *
 * <p>Cada avistamiento pone al buscado en combate con la marca normal de warMod, la misma que un
 * golpe: mientras le vean no puede escaparse cerrando el juego. Mientras está marcado brilla y sale
 * en el mapa. Si le mata otro jugador, ese se lleva la recompensa; el buscado pierde una vida como
 * en cualquier muerte, y no hay más castigo.
 */
public class BountyTicker {
   /** Cada cuánto se renueva el brillo. Algo más que el intervalo de refresco, para que no parpadee. */
   private static final int GLOW_REFRESH_TICKS = 45;
   /** Radio en el que se buscan brújulas de rastro tiradas por el suelo. */
   private static final double DROPPED_TRAIL_RANGE = 24.0;
   /** Cada cuántos ticks se barren. Un cuarto de segundo se lee como instantáneo. */
   private static final int DROPPED_TRAIL_SCAN_TICKS = 5;

   /** Un motivo que se repite dentro de esta ventana no se vuelve a anunciar. */
   private static final long REPEAT_WINDOW_MILLIS = 10L * 60L * 1000L;
   /** Distancia a la que otro jugador delata al buscado, si además le ve. */
   private static final double PLAYER_SIGHT_RANGE = 48.0;
   /** Los aldeanos tienen mucha menos vista, pero hablan igual. */
   private static final double VILLAGER_SIGHT_RANGE = 16.0;
   /** Radio en el que se le carga a un buscado la aparición de un jefe. */
   private static final double BOSS_RANGE = 48.0;
   /** Un jefe con menos de esta edad acaba de aparecer; uno más viejo ya estaba ahí. */
   private static final int BOSS_FRESH_TICKS = 100;
   /** Alcance en el que se busca TNT cebada por el propio buscado. */
   private static final double TNT_RANGE = 64.0;
   /** Cada cuántos ticks se hacen los avistamientos pasivos. Cada segundo basta y no cuesta nada. */
   private static final int SCAN_INTERVAL_TICKS = 20;

   private final BountyState state;
   /** Cuándo se anunció por última vez cada motivo de cada buscado. */
   private final Map<UUID, Map<SightingReason, Long>> announced = new HashMap<>();
   /** Buscados que ahora mismo brillan y salen en el mapa. */
   private final Set<UUID> exposed = new HashSet<>();
   /** Buscados que ya estaban dentro de un territorio: no se les delata de nuevo cada segundo. */
   private final Map<UUID, String> lastClaim = new HashMap<>();
   /** Tareas a las que hay que dejar pasar unos ticks antes de mirar el resultado. */
   private final List<DelayedTask> delayed = new ArrayList<>();
   /** Jefes y TNT que ya se han apuntado, para no contarlos dos veces en cada barrido. */
   private final Set<UUID> creditedEntities = new HashSet<>();
   private int tickCounter;

   public BountyTicker(BountyState state) {
      this.state = state;
   }

   public void tick(MinecraftServer server) {
      this.tickCounter++;
      this.tickDelayed();
      this.burnDroppedTrails(server);
      if (this.tickCounter % SCAN_INTERVAL_TICKS == 0) {
         this.scanSightings(server);
         this.tickExposure(server);
         this.cancelWarBounties(server);
      }
   }

   // ----------------------------------------------------------------- avistamientos

   /**
    * Apunta un avistamiento en todas las órdenes abiertas sobre el jugador y lo anuncia.
    *
    * <p>Además marca al buscado en combate (la marca normal de warMod): mientras le estén viendo no
    * puede desconectarse sin morir.
    */
   public void sight(ServerPlayer player, SightingReason reason) {
      this.sight(player, reason, null);
   }

   /**
    * @param detail quién o qué le delató, cuando se sabe. Sale en el anuncio y queda en la crónica:
    *               saber que te vieron no vale de nada si no sabes quién fue.
    */
   public void sight(ServerPlayer player, SightingReason reason, String detail) {
      List<Bounty> bounties = this.state.activeOn(player.getUUID());
      if (bounties.isEmpty()) {
         return;
      }

      // Todo avistamiento marca en combate, se anuncie o no: dejarse ver es lo que impide desconectarse.
      WarModCompat.combatTag(player);
      long now = System.currentTimeMillis();
      Map<SightingReason, Long> recent = this.announced.computeIfAbsent(player.getUUID(), id -> new EnumMap<>(SightingReason.class));
      Long last = recent.put(reason, now);
      if (last != null && now - last < REPEAT_WINDOW_MILLIS && !reason.repeats()) {
         // El mismo motivo no vuelve a anunciarse mientras se siga repitiendo: sin eso, encender una
         // hilera de TNT llenaría la crónica de líneas idénticas y el chat sería inservible.
         return;
      }

      ServerLevel world = player.serverLevel();
      BlockPos pos = player.blockPosition();
      String dimension = world.dimension().location().toString();
      String serverDate = SkipNightCompat.currentDateOrNull();
      Sighting sighting = new Sighting(reason, dimension, pos.getX(), pos.getY(), pos.getZ(), System.currentTimeMillis(), serverDate, detail);

      for (Bounty bounty : bounties) {
         this.state.addSighting(bounty, sighting);
      }

      MinecraftServer server = world.getServer();
      if (server != null) {
         this.refreshTrails(server, bounties, sighting);
         // Con calendario de SkipNight el aviso lleva la fecha del mundo; sin él, la frase de siempre.
         server.getPlayerList()
            .broadcastSystemMessage(
               Msg.gold(
                  serverDate == null ? "bounty.announce.sighting" : "bounty.announce.sighting_dated",
                  player.getGameProfile().getName(),
                  Msg.reason(reason, detail),
                  String.valueOf(pos.getX()),
                  String.valueOf(pos.getY()),
                  String.valueOf(pos.getZ()),
                  Msg.dimension(dimension),
                  serverDate
               ),
               false
            );
      }
   }

   /**
    * Pone al día las brújulas que siguen a este buscado, estén en la mano o en el fondo del cofre.
    *
    * <p>Se hace en el momento del avistamiento y no cuando alguien la mira, porque una brújula no
    * pregunta: apunta a lo que lleva grabado. Sin esto había que volver al tablón a por una nueva
    * cada vez que el buscado se dejaba ver, y para entonces ya se había movido.
    */
   private void refreshTrails(MinecraftServer server, List<Bounty> bounties, Sighting sighting) {
      for (ServerPlayer holder : server.getPlayerList().getPlayers()) {
         Inventory inventory = holder.getInventory();

         for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            String trailed = TrailCompass.bountyOf(stack);
            if (trailed != null) {
               for (Bounty bounty : bounties) {
                  if (bounty.id.equals(trailed)) {
                     TrailCompass.aim(stack, sighting);
                     break;
                  }
               }
            }
         }
      }
   }

   /** Avistamientos que no nacen de una acción concreta: que le vean, o que pise donde no debe. */
   private void scanSightings(MinecraftServer server) {
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (!this.state.isWanted(player.getUUID()) || player.isSpectator()) {
            continue;
         }

         ServerLevel world = player.serverLevel();
         this.scanClaim(player, world);

         this.scanBoss(player, world);
         this.scanOwnTnt(player, world);

         ServerPlayer witness = this.seenByPlayer(player, world);
         if (witness != null) {
            this.sight(player, SightingReason.SEEN_BY_PLAYER, witness.getGameProfile().getName());
         } else if (this.seenByVillager(player, world)) {
            this.sight(player, SightingReason.SEEN_BY_VILLAGER, null);
         }
      }
   }

   /** @return el testigo más cercano que le ve, o null si nadie le ve. */
   private ServerPlayer seenByPlayer(ServerPlayer player, ServerLevel world) {
      ServerPlayer closest = null;
      double best = PLAYER_SIGHT_RANGE * PLAYER_SIGHT_RANGE;

      for (ServerPlayer other : world.players()) {
         double distance = other.distanceToSqr(player);
         if (other != player && !other.isSpectator() && distance <= best && other.hasLineOfSight(player)) {
            best = distance;
            closest = other;
         }
      }

      return closest;
   }

   /**
    * Jefes recién aparecidos al lado del buscado.
    *
    * <p>Se mira en el barrido y no al crearse la entidad porque el evento de carga de Fabric solo
    * salta con lo que viene de un chunk: comprobado que ni un wither invocado ni un cerdo puesto con
    * un comando lo disparan. Se exige que el jefe acabe de nacer para no delatar a quien simplemente
    * pasa por delante de uno que llevaba ahí un rato.
    */
   private void scanBoss(ServerPlayer player, ServerLevel world) {
      AABB area = player.getBoundingBox().inflate(BOSS_RANGE);

      for (Entity boss : world.getEntities(EntityTypeTest.forClass(Entity.class), area, e -> isBoss(e) && e.tickCount < BOSS_FRESH_TICKS)) {
         if (this.creditedEntities.add(boss.getUUID())) {
            this.sight(player, SightingReason.BOSS_SUMMONED, Msg.raw(boss instanceof WitherBoss ? "bounty.boss.wither" : "bounty.boss.ender_dragon"));
         }
      }
   }

   private static boolean isBoss(Entity entity) {
      return entity instanceof WitherBoss || entity instanceof EnderDragon;
   }

   /** TNT que lleva la firma del buscado: la que se enciende con una flecha en llamas. */
   private void scanOwnTnt(ServerPlayer player, ServerLevel world) {
      AABB area = player.getBoundingBox().inflate(TNT_RANGE);
      boolean lit = false;

      for (Entity entity : world.getEntities(EntityTypeTest.forClass(Entity.class), area, e -> e instanceof PrimedTnt)) {
         if (((PrimedTnt)entity).getOwner() == player && this.creditedEntities.add(entity.getUUID())) {
            lit = true;
         }
      }

      if (lit) {
         this.sight(player, SightingReason.TNT_LIT);
      }
   }

   private boolean seenByVillager(ServerPlayer player, ServerLevel world) {
      Vec3 at = player.position();
      List<? extends Villager> villagers = world.getEntities(
         EntityTypeTest.forClass(Villager.class),
         villager -> villager.distanceToSqr(at) <= VILLAGER_SIGHT_RANGE * VILLAGER_SIGHT_RANGE && villager.hasLineOfSight(player)
      );
      return !villagers.isEmpty();
   }

   /**
    * Pisar territorio reclamado delata, pero solo al entrar: quien vive dentro de una nación no puede
    * quedar marcado eternamente por estar en su casa.
    */
   private void scanClaim(ServerPlayer player, ServerLevel world) {
      String dimension = world.dimension().location().toString();
      String claim = WarModCompat.claimIdAt(dimension, player.getBlockX(), player.getBlockZ());
      String previous = this.lastClaim.put(player.getUUID(), claim);
      if (claim != null && !claim.equals(previous)) {
         // Con el nombre del territorio, no solo «entró en territorio reclamado»: saber que está en
         // Roma es una pista; saber que está «en algún sitio de alguien» no vale para nada.
         this.sight(player, SightingReason.ENTERED_CLAIM, WarModCompat.nationName(claim));
      }
   }

   // ----------------------------------------------------------------- exposición

   /**
    * Mientras un buscado esté en combate, va con luces: brilla y sale en el mapa aunque se oculte.
    *
    * <p>El brillo se renueva cada poco en vez de ponerse una vez con la duración entera, para que se
    * apague solo si el servidor se cae o el jugador deja de estar buscado por cualquier vía.
    */
   private void tickExposure(MinecraftServer server) {
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         UUID id = player.getUUID();
         boolean shouldShow = this.state.isWanted(id) && WarModCompat.isCombatTagged(id);
         if (shouldShow) {
            player.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_REFRESH_TICKS, 0, false, false, true));
            if (this.exposed.add(id)) {
               DynmapCompat.setHunted(player.getGameProfile().getName(), true);
            }
         } else if (this.exposed.remove(id)) {
            release(player);
         }
      }
   }

   /** Le devuelve el anonimato: se acabó el brillo y vuelve a poder esconderse del mapa. */
   private static void release(ServerPlayer player) {
      player.removeEffect(MobEffects.GLOWING);
      DynmapCompat.setHunted(player.getGameProfile().getName(), false);
   }

   /**
    * A quién se le apunta la muerte, con el mismo criterio que el juego para escribir el mensaje.
    *
    * <p>No basta con mirar el golpe. Vanilla saca los mensajes de dos sitios: el daño directo cubre
    * el espadazo, la flecha y la explosión —«was blown up by X»—, pero las caídas y la lava salen del
    * historial de daño de la víctima, que es de donde vienen los «was doomed to fall by X» y los «tried
    * to swim in lava to escape from X». Sin mirar ahí, empujar a alguien a un barranco o a la lava no
    * contaba como caza, que es justo la clase de muerte que un cazador va a buscar.
    */
   public static ServerPlayer killerOf(ServerPlayer victim, DamageSource source) {
      ServerPlayer direct = attackingPlayer(source);
      if (direct != null) {
         return direct;
      }

      // El que más daño le ha hecho hace poco: es a quien el juego le da la muerte.
      if (victim.getKillCredit() instanceof ServerPlayer adversary && adversary != victim) {
         return adversary;
      }

      return victim.getLastAttacker() instanceof ServerPlayer recent && recent != victim ? recent : null;
   }

   /** El jugador detrás del daño, sea de su mano o de algo que haya disparado. */
   public static ServerPlayer attackingPlayer(DamageSource source) {
      if (source.getEntity() instanceof ServerPlayer direct) {
         return direct;
      }

      if (source.getDirectEntity() instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer owner) {
         return owner;
      }

      return null;
   }

   // ----------------------------------------------------------------- muerte

   /**
    * Una muerte ya decidida (nadie la ha cancelado).
    *
    * <p>Si al buscado le mata otro jugador, las órdenes se dan por cobradas y la recompensa es del que
    * le mató. Morir es castigo de sobra: el personaje pierde una vida como en cualquier otra muerte.
    * Muerto por el entorno o por un mob no es una caza: las órdenes siguen abiertas. También cuenta
    * la muerte por desconectarse en combate, que warMod le apunta al último rival que tuvo.
    */
   public void onPlayerDeath(ServerPlayer player, DamageSource source) {
      String victim = player.getGameProfile().getName();
      List<Bounty> bounties = this.state.activeOn(player.getUUID());
      ServerPlayer hunter = killerOf(player, source);

      if (bounties.isEmpty()) {
         if (hunter != null) {
            this.sight(hunter, SightingReason.KILLED_PLAYER, victim);
         }

         return;
      }

      if (hunter == null || hunter == player) {
         this.sight(player, SightingReason.DIED);
         return;
      }

      MinecraftServer server = player.level().getServer();
      if (server == null) {
         return;
      }

      this.sight(hunter, SightingReason.KILLED_PLAYER, victim);
      this.claim(server, player, hunter, bounties);
   }

   /** Da por cobradas todas las órdenes sobre el jugador, a nombre del cazador. */
   private void claim(MinecraftServer server, ServerPlayer player, ServerPlayer hunter, List<Bounty> bounties) {
      long now = System.currentTimeMillis();
      String hunterName = hunter.getGameProfile().getName();

      for (Bounty bounty : bounties) {
         this.state.markClaimed(bounty, hunter.getUUID(), hunterName, now);
      }

      this.announced.remove(player.getUUID());
      if (this.exposed.remove(player.getUUID())) {
         release(player);
      }

      server.getPlayerList()
         .broadcastSystemMessage(Msg.gold("bounty.announce.claimed", player.getGameProfile().getName(), hunterName), false);
   }

   /** Da la caza por hecha sin que nadie muera. Para el banco de pruebas. */
   public boolean forceClaim(ServerPlayer player, ServerPlayer hunter) {
      MinecraftServer server = player.level().getServer();
      List<Bounty> bounties = this.state.activeOn(player.getUUID());
      if (server == null || bounties.isEmpty() || hunter == null) {
         return false;
      }

      this.claim(server, player, hunter, bounties);
      return true;
   }

   // ----------------------------------------------------------------- conexión

   /** Al entrar: se le avisa si le buscan, se le paga lo que se le debía y se suelta a los presos de antes. */
   public void onPlayerJoin(ServerPlayer player) {
      this.lastClaim.remove(player.getUUID());
      this.releaseLegacyPrisoner(player);
      this.warnIfWanted(player);
      this.payRefunds(player);
   }

   public void onPlayerDisconnect(ServerPlayer player) {
      this.lastClaim.remove(player.getUUID());
      this.exposed.remove(player.getUUID());
   }

   /**
    * Los presos que dejó la versión con destierro al End: al entrar se les quita la reaparición en su
    * isla y, si siguen en el End, se les manda a su punto de reaparición normal (el del mundo).
    */
   private void releaseLegacyPrisoner(ServerPlayer player) {
      if (this.state.releaseLegacyPrisoner(player.getUUID()).isEmpty()) {
         return;
      }

      player.setRespawnPosition(Level.OVERWORLD, null, 0.0F, false, false);
      MinecraftServer server = player.level().getServer();
      if (server != null && player.level().dimension() == Level.END) {
         // Un tick después: al entrar, el servidor aún está dando de alta al jugador en su mundo.
         this.schedule(1, () -> {
            if (!player.hasDisconnected()) {
               ServerLevel overworld = server.overworld();
               BlockPos spawn = overworld.getSharedSpawnPos();
               player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, overworld.getSharedSpawnAngle(), 0.0F);
            }
         });
      }

      player.sendSystemMessage(Msg.green("bounty.legacy.released"), false);
      BountyMod.LOGGER.info("{} era preso del destierro antiguo: liberado", player.getGameProfile().getName());
   }

   /**
    * Ejecuta algo dentro de unos ticks.
    *
    * <p>Hace falta porque {@code MinecraftServer.execute} no aplaza nada: llamado desde el propio
    * hilo del servidor ejecuta la tarea en el acto. Servía para lo contrario de lo que parecía —
    * comprobar si un portal se ha abierto justo antes de que vanilla lo abra, por ejemplo.
    */
   public void schedule(int ticks, Runnable task) {
      this.delayed.add(new DelayedTask(ticks, task));
   }

   /**
    * Deshace las brújulas de rastro que acaben en el suelo.
    *
    * <p>Un rastro no se presta ni se hereda: es de quien lo cobró en el tablón. Si se cae al morir o
    * se tira, se pierde, y quien la quiera tendrá que ir a por otra. Se barre cada pocos ticks y solo
    * alrededor de quien esté conectado, que es donde se puede tirar algo.
    */
   private void burnDroppedTrails(MinecraftServer server) {
      if (this.tickCounter % DROPPED_TRAIL_SCAN_TICKS != 0) {
         return;
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         ServerLevel world = player.serverLevel();

         for (Entity entity : world
            .getEntities(EntityTypeTest.forClass(Entity.class), player.getBoundingBox().inflate(DROPPED_TRAIL_RANGE), e -> e instanceof ItemEntity)) {
            ItemEntity item = (ItemEntity)entity;
            if (TrailCompass.is(item.getItem())) {
               item.discard();
            }
         }
      }
   }

   private void tickDelayed() {
      if (this.delayed.isEmpty()) {
         return;
      }

      // Primero se apartan las que tocan y solo después se ejecutan. Una tarea puede programar otra
      // —los reintentos del traslado lo hacen— y hacerlo mientras se recorre la lista la rompe.
      List<Runnable> due = new ArrayList<>();
      Iterator<DelayedTask> it = this.delayed.iterator();

      while (it.hasNext()) {
         DelayedTask task = it.next();
         if (task.ticks > 0) {
            task.ticks--;
         } else {
            it.remove();
            due.add(task.task);
         }
      }

      for (Runnable task : due) {
         task.run();
      }
   }

   private static final class DelayedTask {
      int ticks;
      final Runnable task;

      DelayedTask(int ticks, Runnable task) {
         this.ticks = ticks;
         this.task = task;
      }
   }

   /**
    * Cancela la orden y devuelve a cada uno exactamente lo que puso.
    *
    * <p>Lo de quien está conectado va a su inventario; lo de quien no, queda a deber y se le entrega
    * al entrar. La cuenta se lleva por pila y por dueño, de modo que si en una orden de nación uno
    * puso un diamante y otro dos, cada uno recupera los suyos.
    */
   public void cancelBounty(MinecraftServer server, Bounty bounty) {
      for (Contribution contribution : this.state.cancel(bounty)) {
         UUID owner = contribution.player();
         ServerPlayer online = owner == null ? null : server.getPlayerList().getPlayer(owner);
         if (online != null) {
            deliver(online, contribution);
         } else if (owner != null) {
            this.state.queueRefund(owner, contribution);
         }
      }
   }

   /** Le entrega lo que se le debía de órdenes canceladas mientras no estaba. */
   private void payRefunds(ServerPlayer player) {
      List<Contribution> owed = this.state.takeRefunds(player.getUUID());
      if (owed.isEmpty()) {
         return;
      }

      for (Contribution contribution : owed) {
         deliver(player, contribution);
      }

      player.sendSystemMessage(Msg.green("bounty.refund.received", String.valueOf(owed.size())), false);
   }

   private static void deliver(ServerPlayer player, Contribution contribution) {
      ItemStack stack = RewardItems.decode(contribution.item, player.registryAccess());
      if (stack.isEmpty()) {
         return;
      }

      if (!player.getInventory().add(stack)) {
         player.spawnAtLocation(stack);
      }
   }

   /**
    * Cancela las órdenes que caen sobre gente metida en una guerra.
    *
    * <p>Una guerra ya tiene sus propias reglas y sus propias muertes; dejar que además se pague por
    * cabezas convertiría el frente en un mercado. Al firmarse la paz vuelven a poder ponerse.
    */
   private void cancelWarBounties(MinecraftServer server) {
      if (!WarModCompat.available()) {
         return;
      }

      for (Bounty bounty : new ArrayList<>(this.state.bounties())) {
         UUID target = bounty.target();
         if (bounty.isActive() && target != null && WarModCompat.isAtWar(target)) {
            this.cancelBounty(server, bounty);
            server.getPlayerList().broadcastSystemMessage(Msg.gold("bounty.announce.war_cancelled", bounty.targetName), false);
         }
      }
   }

   /**
    * Le recuerda al buscado, y solo a él, que tiene precio puesto y quién se lo puso.
    *
    * <p>El anuncio de la orden lo vio todo el servidor en su momento, pero el interesado pudo estar
    * desconectado. Al entrar tiene derecho a saber que le buscan, y a saber quién.
    */
   private void warnIfWanted(ServerPlayer player) {
      List<Bounty> bounties = this.state.activeOn(player.getUUID());
      if (bounties.isEmpty()) {
         return;
      }

      List<String> hunters = new ArrayList<>();

      for (Bounty bounty : bounties) {
         if (!hunters.contains(bounty.owner.displayName)) {
            hunters.add(bounty.owner.displayName);
         }
      }

      player.sendSystemMessage(Msg.red("bounty.notify.wanted", String.join(", ", hunters)), false);
   }
}
