package com.bounty.menu;

import com.bounty.command.BountyCommand;
import com.bounty.compat.SkinCompat;
import com.bounty.domain.Bounty;
import com.bounty.domain.Sighting;
import com.bounty.state.BountyState;
import com.bounty.state.RewardItems;
import com.bounty.text.Msg;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;

/**
 * El tablón de los buscados: una cabeza por orden.
 *
 * <p>Es un cofre corriente y no una pantalla propia, de modo que funciona con el cliente vanilla; el
 * mod es solo de servidor. Los huecos son de solo lectura: cada clic se atiende aquí y nunca llega a
 * mover nada, para que no se pueda sacar una cabeza del tablón.
 */
public class BountyMenu extends ChestMenu {
   private static final int ROWS = 6;
   private static final int CAPACITY = ROWS * 9;
   private static final SimpleDateFormat REAL_DATE = new SimpleDateFormat("dd/MM/yyyy HH:mm");
   /** Solo el día, para agrupar cuando no hay calendario del servidor del que tirar. */
   private static final SimpleDateFormat DAY_ONLY = new SimpleDateFormat("dd/MM/yyyy");

   private final BountyState state;
   private final com.bounty.hunt.BountyTicker ticker;
   private final ServerPlayer viewer;
   private final List<Bounty> shown;

   private BountyMenu(
      int syncId,
      Inventory playerInventory,
      Container inventory,
      BountyState state,
      com.bounty.hunt.BountyTicker ticker,
      ServerPlayer viewer,
      List<Bounty> shown
   ) {
      super(net.minecraft.world.inventory.MenuType.GENERIC_9x6, syncId, playerInventory, inventory, ROWS);
      this.state = state;
      this.ticker = ticker;
      this.viewer = viewer;
      this.shown = shown;
   }

   public static void open(BountyState state, com.bounty.hunt.BountyTicker ticker, ServerPlayer player) {
      List<Bounty> shown = visibleTo(state, player);
      if (shown.isEmpty()) {
         player.sendSystemMessage(Msg.gray("bounty.menu.empty"), false);
         return;
      }

      SimpleContainer inventory = new SimpleContainer(CAPACITY);

      for (int i = 0; i < shown.size() && i < CAPACITY; i++) {
         inventory.setItem(i, head(shown.get(i), player, state));
      }

      player.openMenu(
         new SimpleMenuProvider(
            (syncId, playerInventory, viewer) -> new BountyMenu(syncId, playerInventory, inventory, state, ticker, (ServerPlayer)viewer, shown),
            Component.literal(Msg.raw("bounty.menu.title")).withStyle(ChatFormatting.DARK_RED)
         )
      );
   }

   /**
    * Las órdenes en curso las ve todo el mundo — de eso va la caza. Las ya cobradas solo las ve quien
    * todavía tiene algo que recoger en ellas.
    */
   private static List<Bounty> visibleTo(BountyState state, ServerPlayer player) {
      List<Bounty> shown = new ArrayList<>(state.active());

      for (Bounty bounty : state.bounties()) {
         if (bounty.status() == Bounty.Status.CLAIMED && canCollectReward(bounty, player)) {
            shown.add(bounty);
         }
      }

      return shown;
   }

   private static boolean canCollectReward(Bounty bounty, ServerPlayer player) {
      return !bounty.rewardCollected
         && (player.getUUID().toString().equals(bounty.hunterId)
            // Órdenes antiguas sin cazador (de cuando desconectarse te encerraba): vuelve a quien lo puso.
            || bounty.hunterId == null && BountyCommand.canManage(player.getUUID(), bounty));
   }

   private static ItemStack head(Bounty bounty, ServerPlayer viewer, BountyState state) {
      ItemStack stack = icon(bounty, viewer);
      stack.set(DataComponents.CUSTOM_NAME, Component.literal(bounty.targetName).withStyle(ChatFormatting.RED).withStyle(s -> s.withItalic(false)));

      List<Component> lore = new ArrayList<>();
      lore.add(Msg.gray("bounty.menu.lore.owner", bounty.owner.displayName));
      lore.add(Msg.gray("bounty.menu.lore.rewards", String.valueOf(bounty.rewardCount())));

      if (bounty.status() == Bounty.Status.CLAIMED) {
         if (canCollectReward(bounty, viewer)) {
            lore.add(Msg.yellow("bounty.menu.lore.collect_reward"));
         }
      } else {
         Sighting last = bounty.lastSighting();
         if (last == null) {
            lore.add(Msg.gray("bounty.menu.lore.never_seen"));
         } else {
            lore.add(Msg.gray("bounty.menu.lore.last_seen", String.valueOf(last.x), String.valueOf(last.y), String.valueOf(last.z)));
            lore.add(Msg.yellow("bounty.menu.lore.compass"));
         }

         lore.add(Msg.yellow("bounty.menu.lore.history"));
         lore.add(Msg.yellow("bounty.menu.lore.rewards_view"));
      }

      stack.set(DataComponents.LORE, new ItemLore(lore.stream().map(t -> t.copy().withStyle(s -> s.withItalic(false))).map(Component.class::cast).toList()));
      return stack;
   }

   /**
    * Con qué se dibuja la casilla.
    *
    * <p>Mientras la caza sigue abierta, la cabeza del buscado: es a quien hay que reconocer. Una vez
    * cazado ya no interesa su cara sino lo que te llevas, así que la casilla enseña el botín —el
    * primer objeto de la oferta—. De un vistazo se ve qué hay por recoger sin
    * tener que leer ninguna descripción.
    */
   private static ItemStack icon(Bounty bounty, ServerPlayer viewer) {
      if (bounty.status() == Bounty.Status.CLAIMED) {
         if (canCollectReward(bounty, viewer)) {
            ItemStack first = firstReward(bounty, viewer);
            if (!first.isEmpty()) {
               return first;
            }
         }
      }

      ItemStack head = new ItemStack(Items.PLAYER_HEAD);
      UUID target = bounty.target();
      if (target != null) {
         try {
            head.set(DataComponents.PROFILE, faceOf(target, bounty.targetName, viewer));
         } catch (RuntimeException e) {
            // Una cara que no se puede resolver deja una cabeza en blanco, y ya está. El tablón es lo
            // que importa: que no se abra porque una piel viene rara sería mucho peor que una cabeza
            // sin cara. Pasó con pieles personalizadas y por poco se lleva el menú entero por delante.
            com.bounty.BountyMod.LOGGER.error("No se pudo poner la cara de {} en el tablón", bounty.targetName, e);
         }
      }

      return head;
   }

   /**
    * El perfil con el que se dibuja la cara de un buscado, por orden de fiabilidad.
    *
    * <p>Primero el suyo propio si está conectado: ya viene con la piel que lleve puesta, incluidas las
    * personalizadas. Si no lo está, la que SkinRestorer tenga guardada. Y como último recurso, que la
    * busque el juego — que es lo único que había antes y por eso los ausentes salían sin cara.
    */
   public static ResolvableProfile faceOf(UUID target, String name, ServerPlayer viewer) {
      MinecraftServer server = viewer.level().getServer();
      ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(target);
      if (online != null) {
         return new ResolvableProfile(online.getGameProfile());
      }

      com.mojang.authlib.GameProfile saved = SkinCompat.profileWithSavedSkin(target, name);
      return saved != null ? new ResolvableProfile(saved) : new ResolvableProfile(java.util.Optional.empty(), java.util.Optional.of(target), new com.mojang.authlib.properties.PropertyMap());
   }

   /** El primer objeto de la oferta, tal cual se depositó. Vacío si no queda nada legible. */
   private static ItemStack firstReward(Bounty bounty, ServerPlayer viewer) {
      for (com.bounty.domain.Contribution entry : bounty.contributions) {
         ItemStack stack = RewardItems.decode(entry.item, viewer.registryAccess());
         if (!stack.isEmpty()) {
            return stack.copy();
         }
      }

      return ItemStack.EMPTY;
   }

   @Override
   public void clicked(int slotIndex, int button, ClickType actionType, Player player) {
      // Ni un solo clic llega a la lógica de inventario: el tablón se mira, no se toca.
      if (slotIndex < 0 || slotIndex >= CAPACITY || slotIndex >= this.shown.size()) {
         return;
      }

      Bounty bounty = this.shown.get(slotIndex);

      // Ver el botín: clic central, y también mayúsculas+clic. El clic central del cofre solo lo
      // manda el cliente en creativo, así que a secas dejaría fuera a todo el que juegue en survival.
      if (actionType == ClickType.CLONE || actionType == ClickType.QUICK_MOVE) {
         // En el siguiente tick: abrir una pantalla desde el clic de la que se está cerrando es
         // pedirle al servidor que se muerda la cola.
         this.ticker.schedule(1, () -> RewardsMenu.open(this.viewer, bounty));
         return;
      }

      boolean rightClick = button == 1;
      if (bounty.status() == Bounty.Status.CLAIMED) {
         this.collect(bounty);
      } else if (rightClick) {
         this.showHistory(bounty);
      } else {
         this.giveCompass(bounty);
      }
   }

   @Override
   public ItemStack quickMoveStack(Player player, int slot) {
      return ItemStack.EMPTY;
   }

   @Override
   public boolean stillValid(Player player) {
      return player == this.viewer;
   }

   /** Recoge el botín de una orden cobrada. */
   private void collect(Bounty bounty) {
      if (!canCollectReward(bounty, this.viewer)) {
         return;
      }

      List<ItemStack> rewards = RewardItems.decodeAll(bounty.contributions, this.viewer.registryAccess());

      for (ItemStack stack : rewards) {
         deliver(this.viewer, stack);
      }

      this.state.markRewardCollected(bounty);
      this.viewer.sendSystemMessage(Msg.green("bounty.collect.reward", String.valueOf(rewards.size()), bounty.targetName), false);

      this.viewer.closeContainer();
   }

   /** Al inventario si cabe; si no, a los pies. Nunca se pierde nada por tener el inventario lleno. */
   private static void deliver(ServerPlayer player, ItemStack stack) {
      if (!player.getInventory().add(stack.copy())) {
         player.spawnAtLocation(stack);
      }
   }

   /** Una brújula al último avistamiento. Apunta a la posición, no al jugador: la pista se enfría. */
   private void giveCompass(Bounty bounty) {
      Sighting last = bounty.lastSighting();
      if (last == null) {
         this.viewer.sendSystemMessage(Msg.gray("bounty.compass.never_seen", bounty.targetName), false);
         return;
      }

      deliver(this.viewer, com.bounty.hunt.TrailCompass.create(bounty, last));
      this.viewer.sendSystemMessage(Msg.green("bounty.compass.given", bounty.targetName), false);
      this.viewer.closeContainer();
   }

   /** La crónica del buscado: qué hizo, dónde, y en qué fecha del servidor (la real entre paréntesis). */
   /**
    * La crónica del buscado, agrupada por jornadas del calendario del servidor.
    *
    * <p>Un listado corrido de treinta avistamientos no se lee. Puestos por días —con la fecha del
    * mundo de cabecera y debajo lo que pasó ese día— se ve de un vistazo dónde anduvo y cuándo dejó
    * de dejarse ver. La fecha y hora reales van al final de cada línea, en gris, para quien quiera
    * situarlo en el tiempo de verdad sin que estorben a la lectura.
    */
   private void showHistory(Bounty bounty) {
      this.viewer.closeContainer();
      this.viewer.sendSystemMessage(Msg.gold("bounty.history.header", bounty.targetName), false);
      if (bounty.sightings.isEmpty()) {
         this.viewer.sendSystemMessage(Msg.gray("bounty.history.empty"), false);
         return;
      }

      String openDay = null;

      for (Sighting sighting : bounty.sightings) {
         String realDate = REAL_DATE.format(new Date(sighting.at));
         // Sin calendario del servidor cada avistamiento va bajo su propio día real: el agrupado
         // sigue teniendo sentido aunque no haya SkipNight.
         String day = sighting.serverDate != null ? sighting.serverDate : DAY_ONLY.format(new Date(sighting.at));

         if (!day.equals(openDay)) {
            if (openDay != null) {
               // Un renglón en blanco entre jornadas, que es lo que las separa de un vistazo.
               this.viewer.sendSystemMessage(Component.empty(), false);
            }

            openDay = day;
            this.viewer.sendSystemMessage(Msg.yellow("bounty.history.day", day), false);
         }

         Component entry = Msg.gray(
               "bounty.history.entry",
               Msg.reason(sighting.reason(), sighting.detail),
               String.valueOf(sighting.x),
               String.valueOf(sighting.y),
               String.valueOf(sighting.z),
               Msg.dimension(sighting.dimension)
            )
            .copy()
            .append(Component.literal("  " + realDate).withStyle(ChatFormatting.DARK_GRAY));
         this.viewer.sendSystemMessage(entry, false);
      }
   }

   private static ResourceKey<Level> dimensionKey(String id) {
      ResourceLocation identifier = ResourceLocation.tryParse(id == null ? "" : id);
      return identifier == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, identifier);
   }
}
