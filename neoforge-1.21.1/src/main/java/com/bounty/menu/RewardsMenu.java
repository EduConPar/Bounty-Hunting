package com.bounty.menu;

import com.bounty.domain.Bounty;
import com.bounty.state.RewardItems;
import com.bounty.text.Msg;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

/**
 * El escaparate de una recompensa: lo que hay puesto por una cabeza, sin poder tocarlo.
 *
 * <p>Enseñar el botín de verdad y no una lista de nombres importa, porque una espada encantada y una
 * espada a secas se llaman igual: hay que poder pasar el ratón por encima y leerlas.
 */
public class RewardsMenu extends ChestMenu {
   private final ServerPlayer viewer;

   private RewardsMenu(int syncId, Inventory playerInventory, Container inventory, int rows, ServerPlayer viewer) {
      super(rowType(rows), syncId, playerInventory, inventory, rows);
      this.viewer = viewer;
   }

   public static void open(ServerPlayer player, Bounty bounty) {
      List<ItemStack> rewards = RewardItems.decodeAll(bounty.contributions, player.registryAccess());
      if (rewards.isEmpty()) {
         player.sendSystemMessage(Msg.gray("bounty.rewards.empty", bounty.targetName), false);
         return;
      }

      int rows = Math.min(6, Math.max(1, (rewards.size() + 8) / 9));
      SimpleContainer inventory = new SimpleContainer(rows * 9);

      for (int i = 0; i < rewards.size() && i < inventory.getContainerSize(); i++) {
         inventory.setItem(i, rewards.get(i));
      }

      player.openMenu(
         new SimpleMenuProvider(
            (syncId, playerInventory, viewer) -> new RewardsMenu(syncId, playerInventory, inventory, rows, (ServerPlayer)viewer),
            Component.literal(Msg.raw("bounty.rewards.title", bounty.targetName)).withStyle(ChatFormatting.GOLD)
         )
      );
   }

   private static MenuType<ChestMenu> rowType(int rows) {
      return switch (rows) {
         case 1 -> MenuType.GENERIC_9x1;
         case 2 -> MenuType.GENERIC_9x2;
         case 3 -> MenuType.GENERIC_9x3;
         case 4 -> MenuType.GENERIC_9x4;
         case 5 -> MenuType.GENERIC_9x5;
         default -> MenuType.GENERIC_9x6;
      };
   }

   @Override
   public void clicked(int slotIndex, int button, ClickType actionType, Player player) {
      // Solo se mira. El botín es del cazador, no de quien lo curiosea.
   }

   @Override
   public ItemStack quickMoveStack(Player player, int slot) {
      return ItemStack.EMPTY;
   }

   @Override
   public boolean stillValid(Player player) {
      return player == this.viewer;
   }
}
