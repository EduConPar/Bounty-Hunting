package com.bounty.menu;

import com.bounty.state.RewardItems;
import com.bounty.text.Msg;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

/**
 * El cofre donde se deposita lo que se ofrece por una cabeza.
 *
 * <p>Hace falta una pantalla y no un argumento de comando porque una recompensa puede ser cualquier
 * cosa —una espada encantada, una cabeza, un shulker entero— y nadie va a describir eso escribiendo.
 * Lo que se deje aquí dentro sale del inventario de verdad en cuanto se cierra: a partir de ese
 * momento el botín es del cazador y quien lo puso ya no puede recuperarlo.
 */
public class DepositMenu extends ChestMenu {
   private static final int ROWS = 3;
   private static final int CAPACITY = ROWS * 9;

   private final SimpleContainer deposit;
   private final ServerPlayer player;
   private final Consumer<List<com.bounty.domain.Contribution>> onConfirm;
   private boolean handled;

   private DepositMenu(int syncId, Inventory playerInventory, SimpleContainer deposit, ServerPlayer player, Consumer<List<com.bounty.domain.Contribution>> onConfirm) {
      super(MenuType.GENERIC_9x3, syncId, playerInventory, deposit, ROWS);
      this.deposit = deposit;
      this.player = player;
      this.onConfirm = onConfirm;
   }

   /**
    * @param onConfirm recibe las pilas ya serializadas cuando se cierra el cofre con algo dentro. Si
    *                  devuelve sin quedárselas debe encargarse él de devolverlas.
    */
   public static void open(ServerPlayer player, String title, Consumer<List<com.bounty.domain.Contribution>> onConfirm) {
      SimpleContainer deposit = new SimpleContainer(CAPACITY);
      player.openMenu(
         new SimpleMenuProvider(
            (syncId, playerInventory, viewer) -> new DepositMenu(syncId, playerInventory, deposit, (ServerPlayer)viewer, onConfirm),
            Component.literal(title).withStyle(ChatFormatting.DARK_RED)
         )
      );
   }

   @Override
   public void removed(Player closing) {
      super.removed(closing);
      if (this.handled) {
         return;
      }

      this.handled = true;
      List<com.bounty.domain.Contribution> rewards = new ArrayList<>();

      for (int slot = 0; slot < this.deposit.getContainerSize(); slot++) {
         ItemStack stack = this.deposit.getItem(slot);
         if (!stack.isEmpty()) {
            rewards.add(
               new com.bounty.domain.Contribution(
                  this.player.getUUID(), this.player.getGameProfile().getName(), RewardItems.encode(stack, this.player.registryAccess())
               )
            );
            this.deposit.setItem(slot, ItemStack.EMPTY);
         }
      }

      if (rewards.isEmpty()) {
         this.player.sendSystemMessage(Msg.red("bounty.err.no_reward"), false);
         return;
      }

      this.onConfirm.accept(rewards);
   }

   @Override
   public boolean stillValid(Player user) {
      return user == this.player;
   }
}
