package com.bounty.debug;

import com.bounty.domain.Bounty;
import com.bounty.domain.SightingReason;
import com.bounty.hunt.BountyTicker;
import com.bounty.state.BountyState;
import com.bounty.text.Msg;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * El banco de pruebas: {@code /bounty admin ...}.
 *
 * <p>Media docena de cosas de este mod solo pasan cuando se juntan dos personas y una mata a la otra,
 * y eso no se prueba a solas ni se prueba deprisa. Aquí se puede forzar cada pieza por separado:
 * meter jugadores de mentira, disparar cualquier avistamiento a mano o dar una caza por hecha.
 *
 * <p>Todo está detrás del permiso de operador. Va dentro del mod y no en un jar aparte porque para
 * probar hace falta tocar el estado vivo, y desde fuera no se llega a él.
 */
public final class DebugCommands {
   private final BountyState state;
   private final BountyTicker ticker;

   public DebugCommands(BountyState state, BountyTicker ticker) {
      this.state = state;
      this.ticker = ticker;
   }

   public LiteralArgumentBuilder<CommandSourceStack> build() {
      return Commands.literal("admin")
         .requires(s -> s.hasPermission(Commands.LEVEL_GAMEMASTERS))
         .then(
            Commands.literal("crew")
               .executes(ctx -> this.spawnCrew(ctx, 3))
               .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 8)).executes(ctx -> this.spawnCrew(ctx, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count"))))
         )
         .then(Commands.literal("state").executes(this::dumpState))
         .then(Commands.literal("diag").then(Commands.argument("player", EntityArgument.player()).executes(this::diagnose)))
         .then(
            Commands.literal("player")
               .then(
                  Commands.argument("name", StringArgumentType.word())
                     .then(Commands.literal("spawn").executes(this::spawnFake))
                     .then(Commands.literal("remove").executes(this::removeFake))
                     .then(Commands.literal("kill").executes(this::killFake))
                     .then(Commands.literal("respawn").executes(this::respawnFake))
                     .then(Commands.literal("useitem").executes(this::fakeUseItem))
                     .then(
                        Commands.literal("use")
                           .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(this::fakeUseBlock))
                     )
                     .then(
                        Commands.literal("attack")
                           .then(Commands.argument("target", EntityArgument.player()).executes(this::fakeAttack))
                     )
               )
         )
         .then(
            Commands.literal("sight")
               .then(
                  Commands.argument("player", EntityArgument.player())
                     .then(
                        Commands.argument("reason", StringArgumentType.word())
                           .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(reasonIds(), builder))
                           .executes(this::forceSight)
                     )
               )
         )
         .then(
            Commands.literal("claim")
               .then(
                  Commands.argument("target", EntityArgument.player())
                     .then(Commands.argument("hunter", EntityArgument.player()).executes(this::forceClaim))
               )
         )
         .then(Commands.literal("tag").then(Commands.argument("player", EntityArgument.player()).executes(this::showTag)))
         .then(
            Commands.literal("place")
               .then(
                  Commands.argument("target", EntityArgument.player())
                     .then(Commands.argument("owner", EntityArgument.player()).executes(this::placeBounty))
               )
         )
         .then(
            Commands.literal("contribute")
               .then(
                  Commands.argument("bounty", StringArgumentType.string())
                     .then(Commands.argument("who", EntityArgument.player()).executes(this::contribute))
               )
         )
         .then(
            Commands.literal("head")
               .then(Commands.argument("bounty", StringArgumentType.string()).executes(this::giveHead))
         )
         .then(Commands.literal("reset").executes(this::reset));
   }

   // ------------------------------------------------------------------ jugadores de prueba

   /**
    * Suelta una cuadrilla de jugadores de prueba en corro alrededor de quien lo pide.
    *
    * <p>En corro y no encima porque casi todo lo que hay que probar depende de a qué distancia está
    * quién: que te vean, que te peguen, que estén dentro del alcance del avistamiento.
    */
   private int spawnCrew(CommandContext<CommandSourceStack> ctx, int count) {
      CommandSourceStack source = ctx.getSource();
      MinecraftServer server = source.getServer();
      ServerLevel world = source.getLevel();
      Vec3 centre = source.getPosition();
      int spawned = 0;

      for (int i = 0; i < count; i++) {
         String name = CREW_NAMES[i % CREW_NAMES.length];
         if (server.getPlayerList().getPlayerByName(name) != null) {
            continue;
         }

         double angle = i * (Math.PI * 2.0 / count);
         Vec3 spot = centre.add(Math.cos(angle) * 4.0, 0.0, Math.sin(angle) * 4.0);
         FakePlayer.spawn(server, world, name, spot);
         spawned++;
      }

      int total = spawned;
      source.sendSuccess(() -> Msg.green("bounty.admin.crew", String.valueOf(total)), true);
      return total;
   }

   private int spawnFake(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      MinecraftServer server = source.getServer();
      if (server.getPlayerList().getPlayerByName(name) != null) {
         source.sendFailure(Msg.red("bounty.admin.player.exists", name));
         return 0;
      }

      ServerLevel world = source.getLevel();
      Vec3 pos = source.getPosition();
      ServerPlayer fake = FakePlayer.spawn(server, world, name, pos);
      source.sendSuccess(() -> Msg.green("bounty.admin.player.spawned", name, fake.getStringUUID()), true);
      return 1;
   }

   private int removeFake(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      ServerPlayer fake = source.getServer().getPlayerList().getPlayerByName(name);
      if (fake == null) {
         source.sendFailure(Msg.red("bounty.admin.player.missing", name));
         return 0;
      }

      FakePlayer.remove(source.getServer(), fake);
      source.sendSuccess(() -> Msg.green("bounty.admin.player.removed", name), true);
      return 1;
   }

   /** Le mata sin agresor: sirve para la muerte a secas, que también delata. */
   private int killFake(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      ServerPlayer fake = source.getServer().getPlayerList().getPlayerByName(name);
      if (fake == null) {
         source.sendFailure(Msg.red("bounty.admin.player.missing", name));
         return 0;
      }

      fake.kill();
      return 1;
   }

   /**
    * Le hace reaparecer. Un jugador de mentira no tiene a nadie que le pulse el botón de reaparecer,
    * así que sin esto se queda muerto para siempre.
    */
   private int respawnFake(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      ServerPlayer fake = source.getServer().getPlayerList().getPlayerByName(name);
      if (fake == null) {
         source.sendFailure(Msg.red("bounty.admin.player.missing", name));
         return 0;
      }

      source.getServer().getPlayerList().respawn(fake, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
      return 1;
   }

   /**
    * Hace que el jugador de prueba use lo que lleva en la mano sobre un bloque.
    *
    * <p>Es la única forma de probar desde consola los avistamientos que nacen de un clic derecho —la
    * TNT, la cama, el ancla, el portal al End—, porque un jugador de mentira no tiene ratón.
    */
   private int fakeUseBlock(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      ServerPlayer fake = source.getServer().getPlayerList().getPlayerByName(name);
      if (fake == null) {
         source.sendFailure(Msg.red("bounty.admin.player.missing", name));
         return 0;
      }

      BlockPos pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "pos");
      net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
         net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false
      );
      fake.gameMode
         .useItemOn(fake, fake.level(), fake.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
      return 1;
   }

   /** Usa lo que lleva en la mano, como un clic derecho al aire: es como se gasta la perla. */
   private int fakeUseItem(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      ServerPlayer fake = source.getServer().getPlayerList().getPlayerByName(name);
      if (fake == null) {
         source.sendFailure(Msg.red("bounty.admin.player.missing", name));
         return 0;
      }

      fake.gameMode.useItem(fake, fake.level(), fake.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND);
      return 1;
   }

   /** Un golpe de verdad del falso al objetivo: reinicia la marca y, si le remata, dispara la caza. */
   private int fakeAttack(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      String name = StringArgumentType.getString(ctx, "name");
      ServerPlayer fake = source.getServer().getPlayerList().getPlayerByName(name);
      if (fake == null) {
         source.sendFailure(Msg.red("bounty.admin.player.missing", name));
         return 0;
      }

      ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
      fake.attack(target);
      source.sendSuccess(() -> Msg.green("bounty.admin.player.attacked", name, target.getGameProfile().getName()), false);
      return 1;
   }

   // ------------------------------------------------------------------ avistamientos y caza

   private int forceSight(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
      SightingReason reason = SightingReason.byId(StringArgumentType.getString(ctx, "reason"));
      if (reason == null) {
         source.sendFailure(Msg.red("bounty.admin.sight.unknown", String.join(", ", reasonIds())));
         return 0;
      }

      if (!this.state.isWanted(player.getUUID())) {
         source.sendFailure(Msg.red("bounty.admin.sight.not_wanted", player.getGameProfile().getName()));
         return 0;
      }

      int before = totalSightings(this.state, player);
      this.ticker.sight(player, reason);
      int after = totalSightings(this.state, player);
      if (after == before) {
         // El mismo motivo no repite mientras dure la marca: eso no es un fallo, es la regla.
         source.sendSuccess(() -> Msg.yellow("bounty.admin.sight.suppressed", reason.id()), false);
      }

      return 1;
   }

   /** Da la caza por hecha a nombre de otro, sin que nadie muera. */
   private int forceClaim(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
      ServerPlayer hunter = EntityArgument.getPlayer(ctx, "hunter");
      if (!this.ticker.forceClaim(target, hunter)) {
         source.sendFailure(Msg.red("bounty.admin.sight.not_wanted", target.getGameProfile().getName()));
         return 0;
      }

      return 1;
   }

   private int showTag(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
      long remaining = com.bounty.compat.WarModCompat.combatTagRemaining(player.getUUID());
      source.sendSuccess(
         () -> Msg.gray("bounty.admin.tag", player.getGameProfile().getName(), String.valueOf(remaining / 1000L)),
         false
      );
      return 1;
   }

   /**
    * Abre una orden sin pasar por el cofre de depósito, con un diamante de recompensa.
    *
    * <p>El cofre es lo único del mod que no se puede guionizar —hay que arrastrar objetos con el
    * ratón—, así que para probar todo lo que viene después de poner la orden hace falta esta puerta
    * de atrás. El cofre en sí se prueba a mano.
    */
   private int placeBounty(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
      ServerPlayer owner = EntityArgument.getPlayer(ctx, "owner");
      com.bounty.domain.Contribution reward = new com.bounty.domain.Contribution(
         owner.getUUID(),
         owner.getGameProfile().getName(),
         com.bounty.state.RewardItems.encode(new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3), target.registryAccess())
      );
      Bounty bounty = this.state
         .open(
            target.getUUID(),
            target.getGameProfile().getName(),
            com.bounty.domain.BountyOwner.ofPlayer(owner.getUUID(), owner.getGameProfile().getName()),
            List.of(reward),
            System.currentTimeMillis(),
            com.bounty.compat.SkipNightCompat.currentDateOrNull()
         );
      source.getServer()
         .getPlayerList()
         .broadcastSystemMessage(Msg.gold("bounty.announce.opened", bounty.targetName, bounty.owner.displayName, "1"), false);
      source.sendSuccess(() -> Msg.green("bounty.admin.placed", bounty.id), false);
      return 1;
   }

   /** Suma un diamante a una orden a nombre de otro, para poder probar la devolución por aportante. */
   private int contribute(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      Bounty bounty = this.state.bounty(StringArgumentType.getString(ctx, "bounty")).orElse(null);
      if (bounty == null) {
         source.sendFailure(Msg.red("bounty.err.unknown_bounty"));
         return 0;
      }

      ServerPlayer who = EntityArgument.getPlayer(ctx, "who");
      this.state
         .addRewards(
            bounty,
            List.of(
               new com.bounty.domain.Contribution(
                  who.getUUID(),
                  who.getGameProfile().getName(),
                  com.bounty.state.RewardItems.encode(new ItemStack(net.minecraft.world.item.Items.EMERALD, 7), who.registryAccess())
               )
            )
         );
      return 1;
   }

   /** Te da la cabeza que saldría en el tablón, para poder mirarle el perfil con /data. */
   private int giveHead(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer self = source.getPlayer();
      Bounty bounty = this.state.bounty(StringArgumentType.getString(ctx, "bounty")).orElse(null);
      if (self == null || bounty == null || bounty.target() == null) {
         source.sendFailure(Msg.red("bounty.err.unknown_bounty"));
         return 0;
      }

      ItemStack head = new ItemStack(net.minecraft.world.item.Items.PLAYER_HEAD);
      head.set(net.minecraft.core.component.DataComponents.PROFILE, com.bounty.menu.BountyMenu.faceOf(bounty.target(), bounty.targetName, self));
      if (!self.getInventory().add(head)) {
         self.spawnAtLocation(head);
      }

      source.sendSuccess(() -> Component.literal("skinrestorer disponible=" + com.bounty.compat.SkinCompat.available()).withStyle(ChatFormatting.GRAY), false);
      return 1;
   }

   // ------------------------------------------------------------------ estado

   private int dumpState(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      source.sendSuccess(
         () -> Msg.gold("bounty.admin.state.header", String.valueOf(this.state.bounties().size()), String.valueOf(this.state.legacyPrisoners().size())),
         false
      );

      for (Bounty bounty : this.state.bounties()) {
         source.sendSuccess(
            () -> Component.literal(
                  "· " + bounty.id + " → " + bounty.targetName + " [" + bounty.status + "] "
                     + bounty.owner.type() + ":" + bounty.owner.displayName + " · " + bounty.rewardCount() + " obj · "
                     + bounty.sightings.size() + " avist. · cazador=" + bounty.hunterName
                     + " botín=" + bounty.rewardCollected
               )
               .withStyle(ChatFormatting.GRAY),
            false
         );
      }

      for (com.bounty.domain.Prisoner prisoner : this.state.legacyPrisoners()) {
         source.sendSuccess(
            () -> Component.literal("· preso antiguo pendiente de soltar: " + prisoner.playerName).withStyle(ChatFormatting.GRAY),
            false
         );
      }

      return 1;
   }

   /**
    * Radiografía de un jugador: dónde cree el servidor que está y si el mundo sabe encontrarle.
    *
    * <p>Sirve para un jugador «fantasma», al que no se puede pegar ni teletransportar. Si el mundo no
    * le encuentra por su propia posición, la entidad está descolocada entre mundos y eso se ve aquí.
    */
   private int diagnose(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
      ServerLevel world = player.serverLevel();
      boolean foundHere = world.players().contains(player);
      boolean foundByBox = !world
         .getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(ServerPlayer.class), player.getBoundingBox().inflate(1.0), p -> p == player)
         .isEmpty();

      source.sendSuccess(
         () -> Component.literal(
               "· " + player.getGameProfile().getName() + " en " + world.dimension().location()
                  + " @ " + (int)player.getX() + " " + (int)player.getY() + " " + (int)player.getZ()
                  + " · chunk " + player.chunkPosition()
                  + " · en la lista del mundo=" + foundHere
                  + " · localizable por posición=" + foundByBox
                  + " · saltando=" + player.isChangingDimension()
                  + " · quitado=" + player.isRemoved()
            )
            .withStyle(foundHere && foundByBox ? ChatFormatting.GREEN : ChatFormatting.RED),
         false
      );
      return 1;
   }

   /** Borra todo el estado. Para empezar una tanda de pruebas limpia. */
   private int reset(CommandContext<CommandSourceStack> ctx) {
      int removed = this.state.bounties().size();
      this.state.loadFrom(List.of(), List.of(), java.util.Map.of());
      this.state.touch();
      ctx.getSource().sendSuccess(() -> Msg.green("bounty.admin.reset", String.valueOf(removed)), true);
      return removed;
   }

   private static int totalSightings(BountyState state, ServerPlayer player) {
      int total = 0;

      for (Bounty bounty : state.activeOn(player.getUUID())) {
         total += bounty.sightings.size();
      }

      return total;
   }

   private static final String[] CREW_NAMES = {"Ana", "Bob", "Cleo", "Dario", "Eva", "Fito", "Gala", "Hugo"};

   private static List<String> reasonIds() {
      List<String> ids = new ArrayList<>();

      for (SightingReason reason : SightingReason.values()) {
         ids.add(reason.id());
      }

      return ids;
   }
}
