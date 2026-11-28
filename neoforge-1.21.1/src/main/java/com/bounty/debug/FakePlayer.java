package com.bounty.debug;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Jugadores de mentira para probar el mod sin necesitar a nadie más conectado.
 *
 * <p>Casi todo lo que hace este mod necesita dos personas —poner precio a una cabeza, que a alguien
 * le vean, darle caza— y probarlo a solas es imposible. Estos son jugadores del servidor de verdad,
 * no entidades que se les parezcan: cuentan para los avistamientos, se les puede pegar, mueren y se
 * les puede desterrar igual que a cualquiera.
 *
 * <p>El UUID se calcula igual que el del servidor en modo sin conexión, así que un nombre de prueba
 * apunta siempre al mismo jugador aunque se le quite y se le vuelva a meter, y las órdenes puestas
 * sobre él sobreviven al reinicio.
 */
public final class FakePlayer {
   /** Los que hay en marcha. Solo sirve para poder atenderles en el tick de abajo. */
   private static final java.util.Set<UUID> FAKES = java.util.concurrent.ConcurrentHashMap.newKeySet();

   private FakePlayer() {
   }

   /**
    * Confirma por ellos los teletransportes.
    *
    * <p>Un salto entre dimensiones no queda firme hasta que el cliente contesta: hasta entonces el
    * servidor deja al jugador en las coordenadas viejas. Un jugador de mentira no contesta nunca, así
    * que sin esto se quedaba en el mundo nuevo con la posición del anterior y parecía un fallo del
    * mod cuando era del banco de pruebas.
    */
   public static void tick(MinecraftServer server) {
      if (FAKES.isEmpty()) {
         return;
      }

      for (UUID id : FAKES) {
         ServerPlayer fake = server.getPlayerList().getPlayer(id);
         if (fake != null && fake.isChangingDimension()) {
            // El orden importa. Primero se le dice a la conexión que la posición buena es la nueva y
            // solo después se da el salto por confirmado: al revés, la conexión seguía creyendo en la
            // de antes y devolvía al jugador allí, que es lo que hacía que un preso recién sacado del
            // End volviera solo a su isla.
            fake.connection.resetPosition();
            fake.hasChangedDimension();
         }
      }
   }

   public static UUID uuidOf(String name) {
      return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
   }

   public static ServerPlayer spawn(MinecraftServer server, ServerLevel world, String name, Vec3 pos) {
      GameProfile profile = new GameProfile(uuidOf(name), name);
      ServerPlayer player = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
      server.getPlayerList().placeNewPlayer(new FakeConnection(), player, CommonListenerCookie.createInitial(profile, false));
      FAKES.add(profile.getId());
      // Solo se le acerca a quien lo invocó si nadie le ha movido ya. Un preso entra directo a su isla
      // del End, y traerle de vuelta aquí sería fabricar una fuga que no ha ocurrido.
      if (player.level() == world) {
         player.teleportTo(world, pos.x, pos.y, pos.z, java.util.Set.of(), 0.0F, 0.0F);
      }

      return player;
   }

   /**
    * Le desconecta como si cerrara el juego, evento de Fabric incluido.
    *
    * <p>El evento hay que dispararlo a mano. Fabric lo cuelga de {@code channelInactive} y de
    * {@code handleDisconnection}, que es lo que ocurre cuando se cierra el socket de verdad; una
    * conexión de mentira no tiene socket que cerrar, así que por sí sola nunca lo lanzaría y el
    * castigo por desconectarse en combate se quedaría sin probar.
    *
    * <p>Con esto se prueba lo que hace el mod al desconectarse alguien, no el cableado de Fabric que
    * lo avisa: eso ya funciona para los jugadores de carne y hueso.
    */
   public static void remove(MinecraftServer server, ServerPlayer player) {
      FAKES.remove(player.getUUID());
      // Se publica el evento a mano para que quien escuche la desconexión se entere igual que
      // con un jugador de verdad.
      NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
      server.getPlayerList().remove(player);
   }
}
