package com.bounty.command;

import com.bounty.compat.SkipNightCompat;
import com.bounty.compat.WarModCompat;
import com.bounty.domain.Bounty;
import com.bounty.domain.BountyOwner;
import com.bounty.debug.DebugCommands;
import com.bounty.hunt.BountyTicker;
import com.bounty.menu.BountyMenu;
import com.bounty.menu.DepositMenu;
import com.bounty.text.Msg;
import com.bounty.state.BountyState;
import com.bounty.state.RewardItems;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/** Comandos de las órdenes de captura. */
public final class BountyCommand {
   private final BountyState state;
   private final BountyTicker ticker;

   public BountyCommand(BountyState state, BountyTicker ticker) {
      this.state = state;
      this.ticker = ticker;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("bounty")
            .executes(this::openMenu)
            .then(
               Commands.literal("place")
                  .then(
                     Commands.argument("target", StringArgumentType.string())
                        .suggests(this.knownPlayers())
                        .executes(ctx -> this.place(ctx, BountyOwner.Type.PLAYER, null))
                        .then(
                           Commands.literal("nation")
                              .then(
                                 Commands.argument("nation", StringArgumentType.string())
                                    .suggests(this.ledNations())
                                    .executes(ctx -> this.place(ctx, BountyOwner.Type.NATION, StringArgumentType.getString(ctx, "nation")))
                              )
                        )
                        .then(
                           Commands.literal("faction")
                              .then(
                                 Commands.argument("faction", StringArgumentType.string())
                                    .suggests(this.ledFactions())
                                    .executes(ctx -> this.place(ctx, BountyOwner.Type.FACTION, StringArgumentType.getString(ctx, "faction")))
                              )
                        )
                  )
            )
            .then(
               Commands.literal("modify")
                  .then(
                     Commands.argument("bounty", StringArgumentType.string())
                        .suggests(this.openBounties())
                        .executes(this::addReward)
                  )
            )
            .then(Commands.literal("menu").executes(this::openMenu))
            .then(
               Commands.literal("cancel")
                  .then(
                     Commands.argument("bounty", StringArgumentType.string())
                        .suggests(this.openBounties())
                        .executes(this::cancel)
                  )
            )
            .then(new DebugCommands(this.state, this.ticker).build())
      );
   }

   /**
    * Crea la orden. Las recompensas salen del inventario en ese mismo momento: si se guardara solo la
    * promesa, el que la puso podría gastarse los objetos y dejar al cazador sin cobrar.
    */
   private int place(CommandContext<CommandSourceStack> ctx, BountyOwner.Type ownerType, String ownerId) {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.red("bounty.err.not_player"));
         return 0;
      }

      String targetName = StringArgumentType.getString(ctx, "target");
      GameProfileRef target = resolveKnownPlayer(source.getServer(), targetName).orElse(null);
      if (target == null) {
         source.sendFailure(Msg.red("bounty.err.unknown_player", targetName));
         return 0;
      }

      if (target.id().equals(player.getUUID())) {
         source.sendFailure(Msg.red("bounty.err.self"));
         return 0;
      }

      if (WarModCompat.isAtWar(target.id())) {
         source.sendFailure(Msg.red("bounty.err.at_war", target.name()));
         return 0;
      }

      if (com.bounty.compat.PersonajesCompat.isProtected(target.id())) {
         source.sendFailure(Msg.red("bounty.err.protected", target.name()));
         return 0;
      }

      BountyOwner owner = this.resolveOwner(source, player, ownerType, ownerId);
      if (owner == null) {
         return 0;
      }

      MinecraftServer server = source.getServer();
      DepositMenu.open(
         player,
         Msg.raw("bounty.deposit.title", target.name()),
         rewards -> {
            // Mientras el cofre estaba abierto pudo crearse un personaje nuevo: se le devuelve todo.
            if (com.bounty.compat.PersonajesCompat.isProtected(target.id())) {
               returnRewards(player, rewards);
               player.sendSystemMessage(Msg.red("bounty.err.protected", target.name()), false);
               return;
            }

            Bounty bounty = this.state
               .open(target.id(), target.name(), owner, rewards, System.currentTimeMillis(), SkipNightCompat.currentDateOrNull());
            server.getPlayerList()
               .broadcastSystemMessage(Msg.gold("bounty.announce.opened", bounty.targetName, owner.displayName, String.valueOf(rewards.size())), false);
         }
      );
      return 1;
   }

   /** Añadir a una oferta existente. Nunca se puede quitar: una vez prometido, el botín es del cazador. */
   private int addReward(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.red("bounty.err.not_player"));
         return 0;
      }

      Bounty bounty = this.state.bounty(StringArgumentType.getString(ctx, "bounty")).orElse(null);
      if (bounty == null || !bounty.isActive()) {
         source.sendFailure(Msg.red("bounty.err.unknown_bounty"));
         return 0;
      }

      if (!canManage(player.getUUID(), bounty)) {
         source.sendFailure(Msg.red("bounty.err.not_owner", bounty.owner.displayName));
         return 0;
      }

      MinecraftServer server = source.getServer();
      DepositMenu.open(
         player,
         Msg.raw("bounty.deposit.title", bounty.targetName),
         rewards -> {
            // La orden puede haberse cobrado mientras el cofre estaba abierto: entonces no hay dónde
            // meter lo depositado y se le devuelve, porque quedárselo sería robarle.
            if (!bounty.isActive()) {
               returnRewards(player, rewards);
               player.sendSystemMessage(Msg.red("bounty.err.unknown_bounty"), false);
               return;
            }

            this.state.addRewards(bounty, rewards);
            server.getPlayerList()
               .broadcastSystemMessage(Msg.gold("bounty.announce.raised", bounty.targetName, player.getGameProfile().getName()), false);
         }
      );
      return 1;
   }

   /** Devuelve al jugador lo que había depositado: al inventario si cabe, y si no, a sus pies. */
   private static void returnRewards(ServerPlayer player, List<com.bounty.domain.Contribution> rewards) {
      for (ItemStack stack : RewardItems.decodeAll(rewards, player.registryAccess())) {
         if (!player.getInventory().add(stack)) {
            player.spawnAtLocation(stack);
         }
      }
   }

   /** Retira la orden y devuelve lo ofrecido a quien lo puso. Solo quien puede tocarla puede cerrarla. */
   private int cancel(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.red("bounty.err.not_player"));
         return 0;
      }

      Bounty bounty = this.state.bounty(StringArgumentType.getString(ctx, "bounty")).orElse(null);
      if (bounty == null || !bounty.isActive()) {
         source.sendFailure(Msg.red("bounty.err.unknown_bounty"));
         return 0;
      }

      if (!canManage(player.getUUID(), bounty)) {
         source.sendFailure(Msg.red("bounty.err.not_owner", bounty.owner.displayName));
         return 0;
      }

      String target = bounty.targetName;
      this.ticker.cancelBounty(source.getServer(), bounty);
      source.getServer().getPlayerList().broadcastSystemMessage(Msg.gold("bounty.announce.cancelled", target, player.getGameProfile().getName()), false);
      return 1;
   }

   private int openMenu(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null) {
         ctx.getSource().sendFailure(Msg.red("bounty.err.not_player"));
         return 0;
      }

      BountyMenu.open(this.state, this.ticker, player);
      return 1;
   }

   /** Comprueba el permiso para poner la orden a nombre de una nación o facción. */
   private BountyOwner resolveOwner(CommandSourceStack source, ServerPlayer player, BountyOwner.Type type, String id) {
      switch (type) {
         case NATION: {
            if (!WarModCompat.nationExists(id)) {
               source.sendFailure(Msg.red("bounty.err.unknown_nation", id));
               return null;
            }

            if (!WarModCompat.leadsNation(player.getUUID(), id)) {
               source.sendFailure(Msg.red("bounty.err.not_nation_leader", WarModCompat.nationName(id)));
               return null;
            }

            return BountyOwner.ofNation(id, WarModCompat.nationName(id));
         }
         case FACTION: {
            if (!WarModCompat.factionExists(id)) {
               source.sendFailure(Msg.red("bounty.err.unknown_faction", id));
               return null;
            }

            if (!WarModCompat.leadsNationInFaction(player.getUUID(), id)) {
               source.sendFailure(Msg.red("bounty.err.not_faction_leader", WarModCompat.factionName(id)));
               return null;
            }

            return BountyOwner.ofFaction(id, WarModCompat.factionName(id));
         }
         default:
            return BountyOwner.ofPlayer(player.getUUID(), player.getGameProfile().getName());
      }
   }

   /**
    * Quién puede subir la oferta y recoger la perla: el que la puso, cualquier miembro si es de una
    * nación, y cualquier líder de nación miembro si es de una facción.
    */
   public static boolean canManage(UUID player, Bounty bounty) {
      return switch (bounty.owner.type()) {
         case PLAYER -> player.equals(bounty.owner.playerId());
         case NATION -> WarModCompat.belongsToNation(player, bounty.owner.id);
         case FACTION -> WarModCompat.leadsNationInFaction(player, bounty.owner.id);
      };
   }

   /** Cualquiera que haya pisado el servidor alguna vez, esté conectado o no. */
   private static Optional<GameProfileRef> resolveKnownPlayer(MinecraftServer server, String name) {
      ServerPlayer online = server.getPlayerList().getPlayerByName(name);
      if (online != null) {
         return Optional.of(new GameProfileRef(online.getUUID(), online.getGameProfile().getName()));
      }

      return server.getProfileCache().get(name).map(profile -> new GameProfileRef(profile.getId(), profile.getName()));
   }

   private com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> knownPlayers() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(ctx.getSource().getServer().getPlayerList().getPlayerNamesArray(), builder);
   }

   private com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> ledNations() {
      return (ctx, builder) -> {
         ServerPlayer player = ctx.getSource().getPlayer();
         return SharedSuggestionProvider.suggest(player == null ? List.<String>of() : WarModCompat.nationIdsLedBy(player.getUUID()), builder);
      };
   }

   private com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> ledFactions() {
      return (ctx, builder) -> {
         ServerPlayer player = ctx.getSource().getPlayer();
         return SharedSuggestionProvider.suggest(player == null ? List.<String>of() : WarModCompat.factionIdsLedBy(player.getUUID()), builder);
      };
   }

   private com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> openBounties() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(this.state.active().stream().map(b -> b.id), builder);
   }

   private record GameProfileRef(UUID id, String name) {
   }
}
