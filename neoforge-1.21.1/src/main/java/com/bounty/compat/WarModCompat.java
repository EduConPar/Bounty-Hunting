package com.bounty.compat;

import com.warmod.WarMod;
import com.warmod.domain.ChunkKey;
import com.warmod.domain.Faction;
import com.warmod.domain.War;
import com.warmod.domain.Zone;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.neoforged.fml.ModList;

/**
 * Naciones y facciones, leídas de warMod.
 *
 * <p>Es una dependencia blanda: se compila contra warMod pero en runtime todo pasa por
 * {@link #available()}. Sin warMod instalado las recompensas siguen funcionando, solo que únicamente
 * a título personal.
 *
 * <p>Ni un solo tipo de warMod sale de esta clase, y ninguna de sus lambdas se crea antes del corte
 * de {@code available()}. No es manía de estilo: si el resto del mod tocara una {@code Zone} sin
 * warMod delante, la máquina virtual intentaría cargar la clase al enlazar la lambda y el servidor
 * se caería con un {@code NoClassDefFoundError} en vez de seguir funcionando sin naciones.
 */
public final class WarModCompat {
   private static final boolean LOADED = ModList.get().isLoaded("warmod");

   private WarModCompat() {
   }

   public static boolean available() {
      // El corto-circuito importa: sin warMod, WarMod nunca llega a resolverse.
      return LOADED && WarMod.state() != null;
   }

   private static WarState state() {
      return WarMod.state();
   }

   /** Naciones que el jugador lidera y que por tanto puede comprometer en una orden de captura. */
   public static List<String> nationIdsLedBy(UUID player) {
      if (!available()) {
         return List.of();
      }

      List<String> ids = new ArrayList<>();

      for (Zone zone : state().zonesLedBy(player)) {
         ids.add(zone.id);
      }

      return ids;
   }

   /** Facciones en las que el jugador lidera alguna nación. */
   public static List<String> factionIdsLedBy(UUID player) {
      if (!available()) {
         return List.of();
      }

      List<String> ids = new ArrayList<>();

      for (Zone zone : state().zonesLedBy(player)) {
         Optional<Faction> faction = state().effectiveFaction(zone);
         if (faction.isPresent() && !ids.contains(faction.get().id)) {
            ids.add(faction.get().id);
         }
      }

      return ids;
   }

   public static boolean nationExists(String id) {
      return available() && state().zone(id).isPresent();
   }

   public static boolean factionExists(String id) {
      return available() && state().faction(id).isPresent();
   }

   public static boolean leadsNation(UUID player, String nationId) {
      if (!available()) {
         return false;
      }

      Optional<Zone> zone = state().zone(nationId);
      return zone.isPresent() && zone.get().leaders.contains(player);
   }

   /** Si el jugador pertenece a la nación, sea líder o miembro. */
   public static boolean belongsToNation(UUID player, String nationId) {
      if (!available()) {
         return false;
      }

      Optional<Zone> zone = state().zone(nationId);
      return zone.isPresent() && zone.get().isInhabitant(player);
   }

   /**
    * Si el jugador lidera alguna nación de la facción. Es el permiso que se exige para tocar una
    * orden puesta en nombre de una facción: no vale con ser miembro de a pie.
    */
   public static boolean leadsNationInFaction(UUID player, String factionId) {
      if (!available()) {
         return false;
      }

      Optional<Faction> faction = state().faction(factionId);
      if (faction.isEmpty()) {
         return false;
      }

      for (String memberId : faction.get().memberZoneIds) {
         if (leadsNation(player, memberId)) {
            return true;
         }
      }

      return false;
   }

   /**
    * Si el jugador está metido en una guerra en curso, por su nación o por su facción.
    *
    * <p>Las batallas de prueba no cuentan: no son una guerra de verdad y bloquear las recompensas por
    * ellas dejaría el mod inservible durante los entrenamientos.
    */
   public static boolean isAtWar(UUID player) {
      if (!available()) {
         return false;
      }

      for (War war : state().wars()) {
         if (war.practice) {
            continue;
         }

         for (String zoneId : involvedZones(war)) {
            if (belongsToNation(player, zoneId)) {
               return true;
            }
         }

         if (belongsToFaction(player, war.attackerFactionId) || belongsToFaction(player, war.defenderFactionId)) {
            return true;
         }
      }

      return false;
   }

   private static List<String> involvedZones(War war) {
      List<String> zones = new ArrayList<>();
      if (war.attackerZoneId != null) {
         zones.add(war.attackerZoneId);
      }

      if (war.defenderZoneId != null) {
         zones.add(war.defenderZoneId);
      }

      zones.addAll(war.attackerAllyZoneIds);
      zones.addAll(war.defenderAllyZoneIds);
      return zones;
   }

   private static boolean belongsToFaction(UUID player, String factionId) {
      if (factionId == null) {
         return false;
      }

      Optional<Faction> faction = state().faction(factionId);
      if (faction.isEmpty()) {
         return false;
      }

      for (String memberId : faction.get().memberZoneIds) {
         if (belongsToNation(player, memberId)) {
            return true;
         }
      }

      return false;
   }

   public static String nationName(String id) {
      if (!available()) {
         return id;
      }

      Optional<Zone> zone = state().zone(id);
      return zone.isPresent() ? zone.get().displayName : id;
   }

   public static String factionName(String id) {
      if (!available()) {
         return id;
      }

      Optional<Faction> faction = state().faction(id);
      return faction.isPresent() ? faction.get().displayName : id;
   }

   /**
    * El id de la nación dueña del chunk donde está la posición, o null. Es lo que delata a un buscado
    * al pisar territorio reclamado.
    */
   public static String claimIdAt(String dimensionId, int blockX, int blockZ) {
      if (!available()) {
         return null;
      }

      long key = ChunkKey.pack(Math.floorDiv(blockX, 16), Math.floorDiv(blockZ, 16));

      for (Zone zone : state().zones()) {
         if (zone.chunks.contains(key) && worldMatches(zone.world, dimensionId)) {
            return zone.id;
         }
      }

      return null;
   }

   /**
    * Copia de la equivalencia de mundos de warMod. No se reutiliza la suya porque vive en el puente
    * de dynmap y arrastraría sus clases, que aquí no están en el classpath.
    */
   private static boolean worldMatches(String zoneWorld, String dimensionId) {
      if (zoneWorld == null || dimensionId == null) {
         return false;
      }

      String w = normalize(zoneWorld);
      String d = normalize(dimensionId);
      if (w.equals(d)) {
         return true;
      }

      return switch (d) {
         case "overworld" -> w.equals("world");
         case "the_nether" -> w.equals("world_nether") || w.equals("dim_1") || w.equals("nether");
         case "the_end" -> w.equals("world_the_end") || w.equals("dim1") || w.equals("end");
         default -> false;
      };
   }

   /** Pone al jugador en combate con la marca normal de warMod (la de los golpes), o le reinicia la cuenta. */
   public static void combatTag(net.minecraft.server.level.ServerPlayer player) {
      if (LOADED) {
         com.warmod.combat.CombatTag.get().tag(player, null);
      }
   }

   /** Si el jugador está en combate según warMod. Sin warMod nadie lo está. */
   public static boolean isCombatTagged(UUID player) {
      return LOADED && com.warmod.combat.CombatTag.get().isTagged(player);
   }

   /** Milisegundos de marca que le quedan, o 0. */
   public static long combatTagRemaining(UUID player) {
      return LOADED ? com.warmod.combat.CombatTag.get().remaining(player) : 0L;
   }

   private static String normalize(String name) {
      String s = name.toLowerCase(Locale.ROOT);
      if (s.startsWith("minecraft:")) {
         s = s.substring("minecraft:".length());
      }

      return s.replace(':', '_').replace('/', '_').replace('-', '_');
   }
}
