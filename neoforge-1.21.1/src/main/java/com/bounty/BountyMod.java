package com.bounty;

import com.bounty.command.BountyCommand;
import com.bounty.config.BountyConfig;
import com.bounty.hunt.BountyTicker;
import com.bounty.hunt.SightingEvents;
import com.bounty.state.BountyState;
import com.bounty.state.BountyStorage;
import com.bounty.text.Msg;
import java.io.IOException;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Punto de entrada.
 *
 * <p>NeoForge no tiene {@code ModInitializer}: la clase lleva {@link Mod} y todo lo que antes era un
 * callback de Fabric API se registra aquí como oyente del bus de juego, en el mismo orden.
 */
@Mod(BountyMod.MOD_ID)
public class BountyMod {
   public static final String MOD_ID = "bounty";
   public static final Logger LOGGER = LoggerFactory.getLogger("bounty");

   private final BountyState state = new BountyState();
   private final BountyTicker ticker = new BountyTicker(this.state);
   private BountyStorage storage;
   /** Se apaga si el estado en disco estaba corrupto, para no machacar la copia de seguridad. */
   private boolean storageHealthy = true;

   public BountyMod(IEventBus modBus) {
      Msg.init(BountyConfig.load(FMLPaths.CONFIGDIR.get()).language());

      IEventBus gameBus = NeoForge.EVENT_BUS;
      gameBus.addListener(RegisterCommandsEvent.class, event -> new BountyCommand(this.state, this.ticker).register(event.getDispatcher()));
      SightingEvents.register(this.state, this.ticker);
      com.bounty.compat.DynmapCompat.init();
      gameBus.addListener(ServerTickEvent.Post.class, event -> {
         this.ticker.tick(event.getServer());
         // Los jugadores de prueba necesitan que alguien conteste por ellos.
         com.bounty.debug.FakePlayer.tick(event.getServer());
      });
      // La muerte sigue su curso: pierde una vida como cualquiera, y si le mató otro jugador ese cobra.
      // Al final y sin cancelar, para no apuntar como caza una muerte que otro mod impidió.
      gameBus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, LivingDeathEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.ticker.onPlayerDeath(player, event.getSource());
         }
      });
      gameBus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.ticker.onPlayerJoin(player);
         }
      });
      gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.ticker.onPlayerDisconnect(player);
         }
      });

      gameBus.addListener(ServerStartedEvent.class, event -> {
         var server = event.getServer();
         this.storage = new BountyStorage(server.getWorldPath(LevelResource.ROOT).resolve("data/bounty/state.json"));

         try {
            this.storage.load(this.state);
            LOGGER.info("Cargadas {} órdenes de captura", this.state.bounties().size());
         } catch (BountyStorage.CorruptStateException e) {
            this.storageHealthy = false;
            LOGGER.error(
               "El estado de bounty está CORRUPTO. No se ha cargado y no se guardará en esta sesión para proteger la copia en {}. "
                  + "Arregla o borra el fichero y reinicia.",
               e.backup,
               e
            );
         } catch (IOException e) {
            this.storageHealthy = false;
            LOGGER.error("No se pudo leer el estado de bounty; el guardado queda desactivado en esta sesión", e);
         }

         // Se registra después de cargar: si no, la propia carga dispararía un guardado.
         this.state.addListener(this::save);
      });

      gameBus.addListener(ServerStoppingEvent.class, event -> this.save());
      LOGGER.info("bounty inicializado");
   }

   private void save() {
      if (this.storage == null) {
         return;
      }

      if (!this.storageHealthy) {
         LOGGER.warn("Guardado omitido: el estado estaba corrupto al arrancar");
         return;
      }

      try {
         this.storage.save(this.state);
      } catch (IOException e) {
         LOGGER.error("No se pudo guardar el estado de bounty", e);
      }
   }
}
